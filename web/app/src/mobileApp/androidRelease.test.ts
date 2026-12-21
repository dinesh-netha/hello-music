import { describe, expect, it } from 'vitest';
import { formatSize, releaseFrom } from './androidRelease';

describe('releaseFrom', () => {
  it('reads a published release', () => {
    const release = releaseFrom({
      platform: 'android',
      latest: {
        version: 'v1.0.7',
        downloadUrl: 'https://example.com/HelloMusic-1.0.7.apk',
        size: 88_916_488,
        features: ['Dynamic Island', '', 'Automix'],
      },
    });
    expect(release).toEqual({
      version: '1.0.7',
      href: 'https://example.com/HelloMusic-1.0.7.apk',
      direct: true,
      size: 88_916_488,
      features: ['Dynamic Island', 'Automix'],
    });
  });

  it('ignores a missing release or an unsafe link', () => {
    expect(releaseFrom(null)).toBeNull();
    expect(releaseFrom({ platform: 'android', latest: null })).toBeNull();
    expect(releaseFrom({ latest: { version: '1.0.7', downloadUrl: 'javascript:alert(1)' } })).toBeNull();
    expect(releaseFrom({ latest: { version: '1.0.7' } })).toBeNull();
  });
});

describe('formatSize', () => {
  it('rounds to megabytes', () => {
    expect(formatSize(88_916_488)).toBe('85 MB');
    expect(formatSize(5 * 1024 * 1024 + 300_000)).toBe('5.3 MB');
  });
});
