"""Collects songs and covers of a list of artists, so that the app shows covers without the net.

    python3 make_pack.py artists.txt OUT_FOLDER

artists.txt holds one artist per line. A line may end with "= MusicBrainz artist id" where a name is not
enough. Needs curl and Pillow. Run again to go on after a stop: answers are kept in OUT_FOLDER.cache.
OUT_FOLDER goes into the APK with -PcoverPack=OUT_FOLDER. It holds album art, so never commit it.
"""
import concurrent.futures, hashlib, io, json, os, re, subprocess, sys, time, unicodedata, urllib.parse
from PIL import Image

MB, CAA = 'https://musicbrainz.org/ws/2/', 'https://coverartarchive.org/'
SIZE, QUALITY, PAGES = 328, 80, 5
last = 0


def curl(url):
    r = subprocess.run(['curl', '-s', '-L', '-g', '-m', '20', '-A', 'BtCoverLookup/pack', '-w', '\n%{http_code}', url],
                       capture_output=True).stdout
    body, _, code = r.rpartition(b'\n')
    return code.decode(), body


def musicbrainz(path):
    """At most one question a second, as MusicBrainz asks. It often answers 503, which means ask again."""
    global last
    file = os.path.join(cache, hashlib.sha1(path.encode()).hexdigest() + '.json')
    if os.path.exists(file):
        return json.load(open(file))
    for _ in range(60):
        time.sleep(max(0, last + 1.1 - time.time()))
        last = time.time()
        code, body = curl(MB + path)
        if code == '200':
            open(file, 'wb').write(body)
            return json.loads(body)
    raise OSError('MusicBrainz does not answer')


def fold(s):
    return re.sub(r'[\W_]+', '', unicodedata.normalize('NFKC', s).lower())


def find_artist(name):
    """The artist with exactly this name. Thai ones go first, since common words name many bands."""
    q = urllib.parse.quote('artist:"%s" OR alias:"%s"' % (name, name))
    found = [a for a in musicbrainz('artist?fmt=json&limit=25&query=' + q)['artists']
             if fold(name) in [fold(n) for n in [a['name']] + [x['name'] for x in a.get('aliases', [])]]]
    found.sort(key=lambda a: (a.get('country') != 'TH', -a['score']))
    return found[0] if found else None


def songs_of(artist_id):
    songs = []
    for page in range(PAGES):
        d = musicbrainz('recording?fmt=json&limit=100&offset=%d&query=arid:%s' % (page * 100, artist_id))
        songs += d['recordings']
        if len(songs) >= d['count']:
            break
    return songs


def picture(group, kind='release-group'):
    """True when the release (group) has a front cover. Only what the screen shows is kept."""
    file, none = os.path.join(out, group + '.jpg'), os.path.join(cache, group + '.none')
    if os.path.exists(file) or os.path.exists(none):
        return os.path.exists(file)
    for wait in (0, 2, 5, 10):
        time.sleep(wait)
        code, body = curl(CAA + kind + '/' + group + '/front-500')
        if code == '404':
            open(none, 'w').close()
            return False
        if code == '200':
            try:
                image = Image.open(io.BytesIO(body)).convert('RGB')
            except OSError:
                continue
            edge = min(image.size)
            left, top = (image.width - edge) // 2, (image.height - edge) // 2
            image.crop((left, top, left + edge, top + edge)).resize((SIZE, SIZE), Image.LANCZOS).save(
                file, quality=QUALITY, optimize=True)
            return True
    print('   no answer for', group, flush=True)
    return False


def trimmed(song, groups):
    """Only what CoverServer.releases() reads, in the shape MusicBrainz gives."""
    releases, seen = [], set()
    for r in sorted(song.get('releases', []), key=lambda r: r.get('date') or '9999'):
        g = r['release-group']
        if g['id'] in groups and g['id'] not in seen:
            seen.add(g['id'])
            releases.append({'title': r['title'], 'date': r.get('date', ''), 'release-group': {
                k: g[k] for k in ('id', 'primary-type', 'secondary-types') if k in g}})
    credit = [{'name': c['name'], 'joinphrase': c.get('joinphrase', ''), 'artist': {
        'name': c['artist']['name'], 'aliases': [{'name': a['name']} for a in c['artist'].get('aliases', [])]}}
        for c in song['artist-credit']]
    return {'title': song['title'], 'artist-credit': credit, 'releases': releases} if releases else None


def wanted_groups(song):
    """Collections only count for songs that are on nothing else."""
    groups = {r['release-group']['id']: 'Compilation' in r['release-group'].get('secondary-types', [])
              for r in song.get('releases', []) if 'release-group' in r}
    own = [g for g, collection in groups.items() if not collection]
    return own or list(groups)[:4]


def main(list_file):
    index, total, pictures = [], 0, set()
    for line in open(list_file, encoding='utf-8'):
        name, _, artist_id = (p.strip() for p in line.partition('='))
        if not name or name.startswith('#'):
            continue
        try:
            if artist_id:
                names = [name]
            else:
                a = find_artist(name)
                if not a:
                    print('-- not found:', name, flush=True)
                    continue
                artist_id, names = a['id'], [name, a['name']] + [x['name'] for x in a.get('aliases', [])]
            songs = songs_of(artist_id)
            groups = {g for s in songs for g in wanted_groups(s)}
            with concurrent.futures.ThreadPoolExecutor(6) as pool:
                groups = {g for g, ok in zip(groups, pool.map(picture, groups)) if ok}
        except OSError as e:
            print('-- skipped', name, e, flush=True)
            continue
        kept = [t for t in (trimmed(s, groups) for s in songs) if t]
        total += len(kept)
        pictures |= groups
        print('%s: %d of %d songs, %d covers' % (name, len(kept), len(songs), len(groups)), flush=True)
        if not kept:
            continue
        json.dump(kept, open(os.path.join(out, artist_id + '.json'), 'w', encoding='utf-8'),
                  ensure_ascii=False, separators=(',', ':'))
        index.append('\t'.join([artist_id] + sorted({re.sub(r'\s+', ' ', n) for n in names})))
        open(os.path.join(out, 'artists.txt'), 'w', encoding='utf-8').write('\n'.join(index) + '\n')
    print('total: %d artists, %d songs, %d covers' % (len(index), total, len(pictures)), flush=True)


out = os.path.join(os.path.abspath(sys.argv[2]), 'pack')
cache = os.path.abspath(sys.argv[2]) + '.cache'
os.makedirs(out, exist_ok=True)
os.makedirs(cache, exist_ok=True)
if __name__ == '__main__':
    main(sys.argv[1])
