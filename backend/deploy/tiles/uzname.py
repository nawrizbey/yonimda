"""Add name:uz (Uzbek Latin) to every named OSM object: keep existing name:uz,
use Latin names as-is, transliterate Cyrillic (Uzbek/Russian/Karakalpak) and
turn Russian street words into Uzbek suffixes. Normalises o'/g' apostrophes to ʻ."""
import re, sys, osmium

M = {'а':'a','б':'b','в':'v','г':'g','д':'d','ё':'yo','ж':'j','з':'z','и':'i','й':'y','к':'k','л':'l',
     'м':'m','н':'n','о':'o','п':'p','р':'r','с':'s','т':'t','у':'u','ф':'f','х':'x','ц':'ts','ч':'ch',
     'ш':'sh','щ':'sh','ъ':'ʼ','ы':'i','ь':'','э':'e','ю':'yu','я':'ya','ў':'oʻ','қ':'q','ғ':'gʻ','ҳ':'h',
     'ә':'a','ө':'o','ү':'u','ң':'ng','ұ':'u','і':'i','һ':'h'}
VOW = set('аеёиоуэюяўәөүұіыAEЁИОУЭЮЯЎ'.lower())
CYR = re.compile('[А-Яа-яЁёЎўҚқҒғҲҳӘәӨөҮүҢңҰұІіҺһ]')
# Russian/Uzbek-Cyrillic generic words -> Uzbek suffix (moved to the end)
WORDS = [(r'улица|ул\.', 'koʻchasi'), (r'кўчаси|кучаси|кўчаси', 'koʻchasi'), (r'проспект|пр-т\.?|просп\.', 'shoh koʻchasi'),
         (r'переулок|пер\.', 'tor koʻchasi'), (r'тор кўчаси|тор кучаси', 'tor koʻchasi'), (r'площадь|пл\.', 'maydoni'),
         (r'проезд', 'yoʻlagi'), (r'бульвар', 'xiyoboni'), (r'шоссе', 'shossesi'), (r'мост', 'koʻprigi'),
         (r'район', 'tumani'), (r'махалля|махалла|маҳалла|маҳалласи|махалласи', 'mahallasi'), (r'тупик', 'berk koʻchasi')]
WRE = [(re.compile(r'(?<![\wА-Яа-яЁёЎўҚқҒғҲҳ])(' + p + r')(?![\wА-Яа-яЁёЎўҚқҒғҲҳ])', re.I), s) for p, s in WORDS]

def translit(s):
    out = []
    for i, ch in enumerate(s):
        lo = ch.lower()
        if lo not in M and lo != 'е':
            out.append(ch); continue
        if lo == 'е':
            prev = s[i-1].lower() if i else ' '
            r = 'ye' if (i == 0 or not prev.isalpha() or prev in VOW or prev in 'ъь') else 'e'
        else:
            r = M[lo]
        if ch != lo and r:
            nxt = s[i+1] if i + 1 < len(s) else ''
            r = r.upper() if (nxt and nxt.isupper()) else r[0].upper() + r[1:]
        out.append(r)
    return ''.join(out)

APOS = re.compile(r"([oOgG])['‘’`ʼ]")
def uz(name):
    if not CYR.search(name):
        return APOS.sub(lambda m: m.group(1) + 'ʻ', name)
    suffix = None
    for rx, s in WRE:
        if rx.search(name):
            name = rx.sub(' ', name); suffix = s; break
    body = re.sub(r'\s+', ' ', translit(name)).strip(' ,')
    return (body + ' ' + suffix).strip() if suffix else body

class H(osmium.SimpleHandler):
    def __init__(self, w): super().__init__(); self.w = w; self.n = 0
    def fix(self, o):
        t = {k: v for k, v in o.tags}
        if 'name' in t:
            t['name:uz'] = uz(t.get('name:uz') or t['name']); self.n += 1
            return o.replace(tags=t)
        return o
    def node(self, o): self.w.add_node(self.fix(o))
    def way(self, o): self.w.add_way(self.fix(o))
    def relation(self, o): self.w.add_relation(self.fix(o))

if __name__ == '__main__':
    if sys.argv[1] == 'test':
        for s in ['улица Навои', 'А. Навоий кучаси', 'Стоянка районных таксистов', 'Алишер Навои проспект', 'Қизил Шарқ Улица',
                  'Наманганский Район', 'Жар-Арик кўчаси', 'Ўзбек миллий таомлари', "Otaboy Eshonov ko'chasi", 'Yangi Hayot', 'Ёшлик', 'Елена']:
            print(s, '->', uz(s))
    else:
        w = osmium.SimpleWriter(sys.argv[2]); h = H(w); h.apply_file(sys.argv[1]); w.close(); print('named', h.n)
