"""Adds the songs that were really played to a pack, from a Google Takeout of YouTube Music.

    python3 pack_from_history.py takeout.zip OUT_FOLDER

Run it after make_pack.py, with the same OUT_FOLDER. It reads only the YouTube Music entries of the watch
history, and sends titles and artists, nothing else, to ListenBrainz Labs, which looks them up in
MusicBrainz. Songs without a cover are listed, most played first, in OUT_FOLDER.cache/missing.tsv.
The history and the pack are private: never commit them.
"""
import collections, concurrent.futures, glob, hashlib, json, os, re, subprocess, sys, unicodedata, zipfile
import make_pack as pack

LABS = 'https://labs.api.listenbrainz.org/%s/json'
THAI = '\u0e00-\u0e7f'

# ---- CoverMatcher.java, as far as it is needed here ----

BRACKETS = [r'[(\[]\s*(feat|ft|featuring)\b[^)\]]*([)\]]|$)',
            r'[(\[]\s*(official\b[^)\]]*|mv|m/v|lyrics?( video)?)\s*([)\]]|$)',
            r'[(\[]\s*(from\b|ost\b|original (motion picture )?soundtrack|เพลงประกอบ|เพลงจาก)[^)\]]*([)\]]|$)']
VERSION = (r'\b(live|remix|mix|acoustic|version|ver|demo|instrumental|karaoke|backing|cover|session|new|edit|unplugged'
           r'|reprise|remaster(ed)?|rerecorded|concert|piano|orchestra|part|pt)\b')
ENGLISH = re.compile(r'(?<=[%s])(\s{0,3})[(\[](?![^)\]]*%s)(?=[^)\]]*[a-z])[^)\]%s]*([)\]]|$)' % (THAI, VERSION, THAI))


def fold(s):
    return unicodedata.normalize('NFKC', s or '').lower()


def letters(s):
    return ''.join(c for c in s if unicodedata.category(c)[0] in 'LMN')


def plain(s):
    t = fold(s)
    for b in BRACKETS:
        t = re.sub(b, ' ', t)
    return re.sub(r'\s(feat|ft|featuring)\b.*$', '', t)


def key(s):
    return letters(plain(s))


def thai_key(s):
    return letters(ENGLISH.sub(' ', plain(s)))


def same_title(a, b):
    """2 for the same title, 1 when only one of them carries an English name, else 0."""
    x, y = key(a), key(b)
    return 0 if not x or not y else 2 if x == y else 1 if x == thai_key(b) or y == thai_key(a) else 0


def same_artist(a, b):
    def parts(s):
        return [key(p) for p in re.split(r'\s*(?:,|&|;|/|\sx\s|\sand\s)\s*', fold(s))]
    x, y = key(a), key(b)
    return bool(x and y) and (x == y or y in parts(a) or x in parts(b))


# ---- The history ----

def plays(takeout):
    """How often each (title, artist, is a song and not a video) was played."""
    count = collections.Counter()
    with zipfile.ZipFile(takeout) as z:
        for name in z.namelist():
            # The search history is none of our business.
            if not name.endswith(('ประวัติการดู.json', 'watch-history.json')):
                continue
            for e in json.loads(z.read(name).decode('utf-8')):
                title = re.sub(r'^(ดู|Watched) ', '', e.get('title', '')).strip()
                channel = (e.get('subtitles') or [{}])[0].get('name')
                if e.get('header') == 'YouTube Music' and channel and not title.startswith('http'):
                    count[title, re.sub(r' - Topic$', '', channel), channel.endswith(' - Topic')] += 1
    return count


# ---- Looking songs up ----

def labs(service, questions):
    for _ in range(4):
        r = subprocess.run(['curl', '-s', '-m', '20', '-A', 'BtCoverLookup/pack', '-H', 'Content-Type: application/json',
                            '-d', '@-', LABS % service], input=json.dumps(questions).encode(), capture_output=True).stdout
        try:
            return json.loads(r)
        except ValueError:
            pass
    return None


def other_version(title):
    """A live or acoustic one has its own picture. A remaster is the same recording."""
    return re.search(VERSION, re.sub(r'\bremaster(ed)?\b', ' ', fold(title)))


def spellings(title):
    """The title, the title without brackets, and an English name in brackets."""
    if other_version(title):
        return [title]
    bare = re.sub(r'\s*[(\[「【][^)\]」】]*([)\]」】]|$)', '', title).strip()
    inner = [i.strip() for i in re.findall(r'[(\[]([^)\]]+)[)\]]', title)]
    names = [title, bare] + [i for i in inner if re.search('[a-zA-Z]', i) and same_title(bare, title)]
    return list(dict.fromkeys(n for n in names if n))


def look_up(songs):
    """Release ids by song. Exact names first, many at a time. Then a loose search for what is left."""
    file = os.path.join(pack.cache, 'found.json')
    known = {tuple(k): v for k, v in json.load(open(file))} if os.path.exists(file) else {}
    jobs = [(s, n) for s in songs if s not in known for n in spellings(s[0])]
    with concurrent.futures.ThreadPoolExecutor(3) as pool:
        groups = [jobs[i:i + 60] for i in range(0, len(jobs), 60)]
        answers = list(pool.map(lambda g: labs('acr-lookup', [{'artist_credit_name': s[1], 'recording_name': n}
                                                              for s, n in g]), groups))
        for group, answer in zip(groups, answers):
            for r in sorted(answer or [], key=lambda r: r['index']):
                known.setdefault(group[r['index']][0], r['release_mbid'])

    def search(song):
        answer = labs('recording-search', [{'query': song[1] + ' ' + song[0]}])
        if answer is None:
            return song, None
        hits = [(same_title(song[0], r['recording_name']), r['release_mbid']) for r in answer
                if same_artist(song[1], r['artist_credit_name'])]
        return song, max(hits, key=lambda h: h[0], default=(0, ''))[1] if any(h[0] for h in hits) else ''

    with concurrent.futures.ThreadPoolExecutor(6) as pool:
        for song, release in pool.map(search, [s for s in songs if s not in known and songs[s] > 1]):
            if release is not None:
                known[song] = release
    if None not in answers:
        for s in songs:
            if songs[s] == 1:
                known.setdefault(s, '')
    json.dump([[list(k), v] for k, v in known.items()], open(file, 'w', encoding='utf-8'), ensure_ascii=False)
    return {s: known[s] for s in songs if known.get(s)}


def pictures(releases):
    """A picture's name by release: of the release itself, or of another edition of the same album."""
    def fetch(ids, kind):
        ids = sorted(ids)
        with concurrent.futures.ThreadPoolExecutor(6) as pool:
            return {i for i, ok in zip(ids, pool.map(lambda i: pack.picture(i, kind), ids)) if ok}

    good = {r: r for r in fetch(releases, 'release')}
    left, group = sorted(releases - set(good)), {}
    for i in range(0, len(left), 50):
        answer = pack.musicbrainz('release?fmt=json&limit=100&query=reid:(%s)' % '%20OR%20'.join(left[i:i + 50]))
        group.update({r['id']: r['release-group']['id'] for r in answer['releases'] if 'release-group' in r})
    albums = fetch(set(group.values()), 'release-group')
    return {**good, **{r: g for r, g in group.items() if g in albums}}


def discographies():
    """What make_pack.py has collected: (title, every name of the artists, picture)."""
    for file in glob.glob(os.path.join(pack.out, '*-*.json')):
        for s in json.load(open(file, encoding='utf-8')):
            names = [n['name'] for c in s['artist-credit'] for n in [c, c['artist']] + c['artist']['aliases']]
            for r in s['releases']:
                yield s['title'], names, r['release-group']['id']


def video(v, singers):
    """Title and artist of a video such as "Artist - Title [Official MV]". None when it is not that plain."""
    if other_version(v[0]) or re.search(r'\b(covered|original|medley)\b', fold(v[0])):
        return None
    parts = [letters(p) for p in re.split(r'\s[-–:x]\s|[|()\[\]「」【】/]', ENGLISH.sub(' ', plain(v[0])))]
    parts = [p for p in parts if p]
    named = {p for p in parts if p in singers} or {letters(re.sub(r'official$', '', fold(v[1]).strip()))} & singers
    titles = [p for p in parts if p not in named]
    return (titles[0], named.pop()) if titles and len(named) == 1 else None


def main(takeout):
    count = plays(takeout)
    songs = {k: n for k, n in count.items() if k[2]}
    releases = look_up(songs)
    picture_of = pictures(set(releases.values()))
    cover = {s: picture_of[r] for s, r in releases.items() if r in picture_of}

    by_title = collections.defaultdict(list)
    for title, names, group in discographies():
        for k in {key(title), thai_key(title)}:
            by_title[k].append((title, names, group))
    for s in songs:
        if s in cover:
            continue
        hits = [(same_title(s[0], t), g) for k in {key(s[0]), thai_key(s[0])} for t, names, g in by_title.get(k, [])
                if any(same_artist(s[1], n) for n in names)]
        if any(h[0] for h in hits):
            cover[s] = max(hits, key=lambda h: h[0])[1]

    known = {(thai_key(t), key(a)): g for (t, a, _), g in cover.items()}
    singers = {a for _, a in known}
    for v in count:
        if not v[2]:
            picture = known.get(video(v, singers))
            if picture:
                cover[v] = picture

    artists = collections.defaultdict(list)
    for (title, artist, _), picture in cover.items():
        artists[artist].append({'title': title, 'artist-credit': [{'name': artist}], 'releases': [
            {'title': title, 'release-group': {'id': picture, 'primary-type': 'Album'}}]})
    index = os.path.join(pack.out, 'artists.txt')
    lines = [l for l in open(index, encoding='utf-8').read().splitlines() if not l.startswith('h_')] \
        if os.path.exists(index) else []
    for artist, entries in artists.items():
        file = 'h_' + hashlib.sha1(artist.encode()).hexdigest()[:12]
        json.dump(entries, open(os.path.join(pack.out, file + '.json'), 'w', encoding='utf-8'),
                  ensure_ascii=False, separators=(',', ':'))
        lines.append(file + '\t' + re.sub(r'\s+', ' ', artist))
    open(index, 'w', encoding='utf-8').write('\n'.join(lines) + '\n')

    with open(os.path.join(pack.cache, 'missing.tsv'), 'w', encoding='utf-8') as f:
        for (title, artist, _), n in count.most_common():
            if (title, artist, _) not in cover:
                f.write('%d\t%s\t%s\n' % (n, artist, title))
    print('%d of %d songs and videos, %d%% of all plays, %d pictures' % (
        len(cover), len(count), 100 * sum(count[s] for s in cover) / sum(count.values()), len(set(cover.values()))))


if __name__ == '__main__':
    main(sys.argv[1])
