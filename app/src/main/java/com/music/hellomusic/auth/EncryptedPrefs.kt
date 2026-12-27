package com.music.hellomusic.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.music.hellomusic.data.DebugLog as Log

/**
 * Encrypted preferences that repair themselves when their keyset stops
 * matching the device's Keystore.
 *
 * An [EncryptedSharedPreferences] file carries its Tink keyset wrapped by a
 * Keystore key, and the Keystore key never leaves the device. Anything that
 * restores the file without the key (auto-backup, a device transfer) leaves a
 * keyset nothing can unwrap: every open fails with keymint's
 * `VERIFICATION_FAILED`, measured on-device on every launch, and the old
 * fallback then kept credentials in plain prefs forever. The file's contents
 * are unreadable either way, so it is deleted and recreated, and whatever the
 * plain fallback collected meanwhile is moved back in.
 *
 * A Keystore that can't be used at all, which a handful of OEM builds ship,
 * still degrades to the plain file rather than failing launch.
 */
internal object EncryptedPrefs {

    private const val TAG = "HelloMusic"
    private const val KEYSTORE_RETRY_MS = 60L

    /** Pauses between a strict store's attempts: giving up signs the listener out until the next launch. */
    private val STRICT_RETRIES_MS = longArrayOf(60L, 200L, 400L)

    /** Tink's own entry inside the prefs file; its presence is what makes a failed open a stale keyset. */
    private const val KEYSET_ENTRY = "__androidx_security_crypto_encrypted_prefs_key_keyset__"

    /** One store per file per process; every failed open was a Keystore round trip. */
    private val opened = HashMap<String, SharedPreferences>()

    /** Names currently backed by an in-memory store because Keystore was unavailable. */
    private val volatileStores = HashSet<String>()

    @Synchronized
    fun isVolatileFallback(name: String): Boolean = name in volatileStores

    @Synchronized
    fun open(context: Context, name: String, plainName: String): SharedPreferences =
        opened.getOrPut(name) { resolve(context.applicationContext, name, plainName) }

    /**
     * Encrypted-only store for high-value credentials (session cookies, bearer
     * tokens, passwords). Never writes a plaintext copy to disk: migrates and
     * deletes any legacy [legacyPlainName] file when Keystore succeeds, and
     * falls back to an in-memory-only store (failing closed on persistence)
     * when Keystore cannot be used. That store starts from what an older build
     * left in the legacy file, so updating doesn't sign the listener out.
     */
    @Synchronized
    fun openStrictOrMemory(context: Context, name: String, legacyPlainName: String): SharedPreferences =
        opened.getOrPut(name) { resolveStrict(context.applicationContext, name, legacyPlainName) }

    /**
     * Encrypted-only store for secrets that must never have a plaintext
     * fallback. Returns null when the Keystore/keyset cannot initialize or
     * read; callers must fail closed rather than write a plaintext copy.
     */
    fun openSecure(context: Context, name: String): SharedPreferences? =
        runCatching { create(context.applicationContext, name) }.getOrNull()

    private fun resolveStrict(context: Context, name: String, legacyPlainName: String): SharedPreferences {
        fun inMemory(): SharedPreferences {
            volatileStores.add(name)
            return InMemorySharedPreferences(context.getSharedPreferences(legacyPlainName, Context.MODE_PRIVATE))
        }
        val encrypted = try {
            createPatiently(context, name)
        } catch (e: Throwable) {
            val staleKeyset = isUnverifiable(e) &&
                context.getSharedPreferences(name, Context.MODE_PRIVATE).contains(KEYSET_ENTRY)
            if (!staleKeyset) {
                Log.w(TAG, "EncryptedSharedPreferences unavailable for $name; using in-memory store (no plaintext disk write): ${describe(e)}")
                return inMemory()
            }
            Log.w(TAG, "$name's keyset no longer matches this device's Keystore (${describe(e)}); recreating it")
            context.deleteSharedPreferences(name)
            try {
                create(context, name)
            } catch (retry: Throwable) {
                Log.w(TAG, "$name could not be recreated; using in-memory store (no plaintext disk write): ${describe(retry)}")
                return inMemory()
            }
        }
        moveIn(context, legacyPlainName, encrypted, name)
        return encrypted
    }

    private fun resolve(context: Context, name: String, plainName: String): SharedPreferences {
        val encrypted = try {
            // The Keystore is another process and can be briefly unavailable
            // right after boot. One failure isn't worth the plain file.
            runCatching { create(context, name) }.getOrElse {
                Thread.sleep(KEYSTORE_RETRY_MS)
                create(context, name)
            }
        } catch (e: Throwable) {
            val staleKeyset = isUnverifiable(e) &&
                context.getSharedPreferences(name, Context.MODE_PRIVATE).contains(KEYSET_ENTRY)
            if (!staleKeyset) {
                Log.w(TAG, "EncryptedSharedPreferences unavailable for $name, falling back: ${describe(e)}")
                return context.getSharedPreferences(plainName, Context.MODE_PRIVATE)
            }
            Log.w(TAG, "$name's keyset no longer matches this device's Keystore (${describe(e)}); recreating it")
            context.deleteSharedPreferences(name)
            try {
                create(context, name)
            } catch (retry: Throwable) {
                Log.w(TAG, "$name could not be recreated, falling back: ${describe(retry)}")
                return context.getSharedPreferences(plainName, Context.MODE_PRIVATE)
            }
        }
        moveIn(context, plainName, encrypted, name)
        return encrypted
    }

    /**
     * [create], riding out a Keystore that is briefly unavailable, as it can be
     * right after a boot or an app update. A keyset that fails verification is
     * not retried: no wait changes that.
     */
    private fun createPatiently(context: Context, name: String): SharedPreferences {
        for (pause in STRICT_RETRIES_MS) {
            try {
                return create(context, name)
            } catch (e: Throwable) {
                if (isUnverifiable(e)) throw e
                Thread.sleep(pause)
            }
        }
        return create(context, name)
    }

    private fun create(context: Context, name: String): SharedPreferences =
        EncryptedSharedPreferences.create(
            context,
            name,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )

    /**
     * Moves what an earlier fallback wrote into the encrypted store, then
     * deletes the plain file.
     *
     * Plain values win over encrypted ones: while the fallback was in use it
     * was the only store being written. The plain file is deleted only after
     * every value reads back from the encrypted store, so a failure part-way
     * leaves it as the source of truth and the next launch tries again.
     */
    private fun moveIn(context: Context, plainName: String, encrypted: SharedPreferences, name: String) {
        val entries = context.getSharedPreferences(plainName, Context.MODE_PRIVATE).all
        if (entries.isEmpty()) return
        val edit = encrypted.edit()
        for ((key, value) in entries) {
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        if (!edit.commit()) {
            Log.w(TAG, "could not write $plainName into $name; keeping the plain copy")
            return
        }
        val stored = encrypted.all
        val unmatched = entries.keys.filter { stored[it] != entries[it] }
        if (unmatched.isNotEmpty()) {
            Log.w(TAG, "${unmatched.size} of ${entries.size} entries from $plainName did not read back; keeping the plain copy")
            return
        }
        context.deleteSharedPreferences(plainName)
        Log.d(TAG, "moved ${entries.size} entries from $plainName into $name")
    }

    /**
     * Whether [e] says the stored keyset failed verification, which no retry
     * can change, as opposed to a Keystore that is merely unavailable.
     */
    private fun isUnverifiable(e: Throwable): Boolean = causes(e).any {
        it is javax.crypto.AEADBadTagException ||
            it.javaClass.name.endsWith("InvalidProtocolBufferException") ||
            // android.security.KeyStoreException is API 33+; matched by name so older devices never load it.
            (it.javaClass.name == "android.security.KeyStoreException" &&
                it.message.orEmpty().contains("VERIFICATION_FAILED", ignoreCase = true))
    }

    private fun describe(e: Throwable): String =
        causes(e).joinToString(" <- ") { "${it.javaClass.name}: ${it.message}" }

    private fun causes(e: Throwable): List<Throwable> =
        generateSequence(e) { it.cause?.takeIf { cause -> cause !== it } }.take(8).toList()

    /**
     * Ephemeral in-memory [SharedPreferences] so broken-Keystore devices never persist secrets in plaintext.
     *
     * Starts from [legacy], the plain file an older build may have left. Nothing
     * is ever written there; an entry that is changed or removed here is only
     * deleted from it, so signing out can't be undone by the next launch.
     */
    internal class InMemorySharedPreferences(private val legacy: SharedPreferences? = null) : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>(legacy?.all.orEmpty())
        private val listeners = LinkedHashSet<SharedPreferences.OnSharedPreferenceChangeListener>()

        @Synchronized override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        @Synchronized override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue
        @Synchronized override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        }
        @Synchronized override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        @Synchronized override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        @Synchronized override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        @Synchronized override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        @Synchronized override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()
        @Synchronized override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners.add(listener)
        }
        @Synchronized override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners.remove(listener)
        }

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = HashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) { pending[key] = value; removals.remove(key) } }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                if (key != null) { pending[key] = values?.toSet(); removals.remove(key) }
            }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) { pending[key] = value; removals.remove(key) } }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) { pending[key] = value; removals.remove(key) } }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) { pending[key] = value; removals.remove(key) } }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) { pending[key] = value; removals.remove(key) } }
            override fun remove(key: String?) = apply { if (key != null) { pending.remove(key); removals.add(key) } }
            override fun clear() = apply { clearAll = true; pending.clear(); removals.clear() }
            override fun commit(): Boolean { applyChanges(); return true }
            override fun apply() { applyChanges() }

            private fun applyChanges() {
                val changedKeys: List<String>
                val snapshotListeners: List<SharedPreferences.OnSharedPreferenceChangeListener>
                synchronized(this@InMemorySharedPreferences) {
                    val changed = LinkedHashSet<String>()
                    if (clearAll) {
                        changed.addAll(data.keys)
                        data.clear()
                    }
                    for (key in removals) {
                        if (data.remove(key) != null || changed.contains(key)) changed.add(key)
                    }
                    for ((key, value) in pending) {
                        if (value == null) {
                            data.remove(key)
                        } else {
                            data[key] = value
                        }
                        changed.add(key)
                    }
                    changedKeys = changed.toList()
                    legacy?.all?.filter { (key, value) -> data[key] != value }?.keys
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { stale -> legacy.edit().apply { stale.forEach(::remove) }.commit() }
                    snapshotListeners = listeners.toList()
                }
                for (listener in snapshotListeners) {
                    for (key in changedKeys) {
                        listener.onSharedPreferenceChanged(this@InMemorySharedPreferences, key)
                    }
                }
            }
        }
    }
}
