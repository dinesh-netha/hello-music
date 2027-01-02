import { describe, expect, it } from 'vitest';
import { signedAllowed } from '../../../extension/lib/signedEndpoints';
import { fromOwnPage } from '../../localProxy';

describe('the local proxy', () => {
  const host = 'localhost:5173';

  it('answers its own pages', () => {
    expect(fromOwnPage({ host, origin: `http://${host}`, 'sec-fetch-site': 'same-origin' })).toBe(true);
    expect(fromOwnPage({ host, 'sec-fetch-site': 'same-origin' })).toBe(true);
  });

  it('refuses other sites, other local ports and opaque origins', () => {
    expect(fromOwnPage({ host, origin: 'https://example.com', 'sec-fetch-site': 'cross-site' })).toBe(false);
    expect(fromOwnPage({ host, origin: 'http://localhost:3000' })).toBe(false);
    expect(fromOwnPage({ host, origin: 'null' })).toBe(false);
    expect(fromOwnPage({ host, 'sec-fetch-site': 'cross-site' })).toBe(false);
  });
});

describe('signed requests', () => {
  it('go to the endpoints the player uses', () => {
    expect(signedAllowed('https://music.youtube.com/youtubei/v1/browse?prettyPrint=false')).toBe(true);
    expect(signedAllowed('https://www.youtube.com/youtubei/v1/like/like')).toBe(true);
  });

  it('go nowhere else', () => {
    expect(signedAllowed('https://www.youtube.com/youtubei/v1/comment/create_comment')).toBe(false);
    expect(signedAllowed('https://music.youtube.com/youtubei/v1/playlist/delete')).toBe(false);
    expect(signedAllowed('https://music.youtube.com/youtubei/v1/browse/../playlist/delete')).toBe(false);
    expect(signedAllowed('https://music.youtube.com.example.com/youtubei/v1/browse')).toBe(false);
    expect(signedAllowed('http://music.youtube.com/youtubei/v1/browse')).toBe(false);
    expect(signedAllowed('not a url')).toBe(false);
  });
});
