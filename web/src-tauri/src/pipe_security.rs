//! Keeps the desktop app's named pipe between programs of the same Windows user.
//!
//! The pipe carries signed-in YouTube Music requests, and a default pipe can be
//! read by every account on the PC. So the server creates it for this user
//! only, and the native host checks who owns the server before it talks to it:
//! another account could otherwise create a pipe of the same name first.

use std::ffi::c_void;
use std::io;
use std::os::windows::io::AsRawHandle;
use std::ptr;
use tokio::net::windows::named_pipe::{NamedPipeClient, NamedPipeServer, ServerOptions};
use windows_sys::Win32::Foundation::{CloseHandle, LocalFree, HANDLE};
use windows_sys::Win32::Security::Authorization::{
    ConvertSidToStringSidW, ConvertStringSecurityDescriptorToSecurityDescriptorW, SDDL_REVISION_1,
};
use windows_sys::Win32::Security::{
    GetTokenInformation, TokenUser, PSECURITY_DESCRIPTOR, SECURITY_ATTRIBUTES, TOKEN_QUERY,
    TOKEN_USER,
};
use windows_sys::Win32::System::Pipes::GetNamedPipeServerProcessId;
use windows_sys::Win32::System::Threading::{
    GetCurrentProcess, OpenProcess, OpenProcessToken, PROCESS_QUERY_LIMITED_INFORMATION,
};

/// Closes a handle this module opened.
struct OwnedHandle(HANDLE);

impl Drop for OwnedHandle {
    fn drop(&mut self) {
        // SAFETY: the handle came from a successful open and is closed once.
        unsafe { CloseHandle(self.0) };
    }
}

/// The SID of the user a process runs as, in its `S-1-5-…` form.
fn user_sid_of(process: HANDLE) -> io::Result<String> {
    // SAFETY: every pointer refers to a live local, buffers are sized by the
    // first GetTokenInformation call, and what the API allocates is freed here.
    unsafe {
        let mut token: HANDLE = ptr::null_mut();
        if OpenProcessToken(process, TOKEN_QUERY, &mut token) == 0 {
            return Err(io::Error::last_os_error());
        }
        let token = OwnedHandle(token);

        let mut size = 0u32;
        GetTokenInformation(token.0, TokenUser, ptr::null_mut(), 0, &mut size);
        if size == 0 {
            return Err(io::Error::last_os_error());
        }
        // u64 elements: TOKEN_USER holds a pointer and has to be aligned for one.
        let mut buffer = vec![0u64; (size as usize).div_ceil(8)];
        let filled = GetTokenInformation(
            token.0,
            TokenUser,
            buffer.as_mut_ptr().cast::<c_void>(),
            size,
            &mut size,
        );
        if filled == 0 {
            return Err(io::Error::last_os_error());
        }
        let user = &*buffer.as_ptr().cast::<TOKEN_USER>();

        let mut text: *mut u16 = ptr::null_mut();
        if ConvertSidToStringSidW(user.User.Sid, &mut text) == 0 {
            return Err(io::Error::last_os_error());
        }
        let length = (0..).take_while(|&i| *text.add(i) != 0).count();
        let sid = String::from_utf16_lossy(std::slice::from_raw_parts(text, length));
        LocalFree(text.cast::<c_void>());
        Ok(sid)
    }
}

fn current_user_sid() -> io::Result<String> {
    // SAFETY: GetCurrentProcess returns a pseudo handle that needs no closing.
    user_sid_of(unsafe { GetCurrentProcess() })
}

/// Creates one instance of the pipe that only this user (and Windows itself) can open.
///
/// `first` refuses a name that already exists, so keep passing true until it has worked once.
pub fn create_user_only_pipe(name: &str, first: bool) -> io::Result<NamedPipeServer> {
    let sddl: Vec<u16> = format!("D:P(A;;GA;;;{})(A;;GA;;;SY)", current_user_sid()?)
        .encode_utf16()
        .chain(Some(0))
        .collect();
    let mut descriptor: PSECURITY_DESCRIPTOR = ptr::null_mut();
    // SAFETY: `sddl` is NUL terminated; the descriptor outlives the create call and is freed after it.
    unsafe {
        let converted = ConvertStringSecurityDescriptorToSecurityDescriptorW(
            sddl.as_ptr(),
            SDDL_REVISION_1,
            &mut descriptor,
            ptr::null_mut(),
        );
        if converted == 0 {
            return Err(io::Error::last_os_error());
        }
        let mut attributes = SECURITY_ATTRIBUTES {
            nLength: std::mem::size_of::<SECURITY_ATTRIBUTES>() as u32,
            lpSecurityDescriptor: descriptor,
            bInheritHandle: 0,
        };
        let server = ServerOptions::new()
            .first_pipe_instance(first)
            .reject_remote_clients(true)
            .create_with_security_attributes_raw(
                name,
                ptr::from_mut(&mut attributes).cast::<c_void>(),
            );
        LocalFree(descriptor);
        server
    }
}

/// Whether the program serving this pipe runs as the same user. False when it can't be told.
pub fn server_is_same_user(client: &NamedPipeClient) -> bool {
    // SAFETY: the pipe handle is live for the call, and the process handle is closed by OwnedHandle.
    unsafe {
        let mut pid = 0u32;
        if GetNamedPipeServerProcessId(client.as_raw_handle() as HANDLE, &mut pid) == 0 {
            return false;
        }
        let process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
        if process.is_null() {
            return false;
        }
        let process = OwnedHandle(process);
        match (user_sid_of(process.0), current_user_sid()) {
            (Ok(server), Ok(own)) => server == own,
            _ => false,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::net::windows::named_pipe::ClientOptions;

    #[tokio::test]
    async fn the_same_user_can_connect_and_is_recognised() {
        let name = format!(r"\\.\pipe\hellomusic-test-{}", std::process::id());
        let server = create_user_only_pipe(&name, true).expect("create the pipe");
        let client = ClientOptions::new().open(&name).expect("open the pipe");
        server.connect().await.expect("accept the client");
        assert!(server_is_same_user(&client));
        assert!(create_user_only_pipe(&name, false).is_ok());
    }

    // Wine ignores the flag behind this; Windows refuses the second one.
    #[tokio::test]
    async fn a_name_that_is_taken_is_not_joined() {
        let name = format!(r"\\.\pipe\hellomusic-taken-{}", std::process::id());
        let _server = create_user_only_pipe(&name, true).expect("create the pipe");
        assert!(create_user_only_pipe(&name, true).is_err());
    }

    #[test]
    fn the_user_has_a_sid() {
        assert!(current_user_sid().unwrap().starts_with("S-1-"));
    }
}
