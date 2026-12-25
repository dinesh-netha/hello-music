/**
 * The InnerTube endpoints a signed request may use: what the player needs, and
 * nothing that comments, uploads, chats or deletes as the user. A new feature
 * that calls another endpoint adds it here.
 */
const SIGNED_ENDPOINTS = new Set([
  'account/accounts_list',
  'att/get',
  'browse',
  'browse/edit_playlist',
  'config',
  'feedback',
  'get_transcript',
  'like/dislike',
  'like/like',
  'like/removelike',
  'music/get_queue',
  'music/get_search_suggestions',
  'navigation/resolve_url',
  'next',
  'player',
  'playlist/create',
  'playlist/get_add_to_playlist',
  'search',
  'subscription/subscribe',
  'subscription/unsubscribe',
]);
const INNERTUBE_PATH = '/youtubei/v1/';

/** Whether a signed request may go to [url]: YouTube's own InnerTube, never an account or settings page. */
export function signedAllowed(url: string): boolean {
  let target: URL;
  try {
    target = new URL(url);
  } catch {
    return false;
  }
  return (
    (target.origin === 'https://music.youtube.com' || target.origin === 'https://www.youtube.com') &&
    target.pathname.startsWith(INNERTUBE_PATH) &&
    SIGNED_ENDPOINTS.has(target.pathname.slice(INNERTUBE_PATH.length))
  );
}
