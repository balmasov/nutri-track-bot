"""Draft generator for src/main/resources/db/seed/food_alias_ru.csv (output needs human review).

Input foods.tsv (source, source_ref, name_en, state of active, non-superseded generic foods) from an
imported database:
  psql -At -F $'\t' -c "select source, source_ref, name_en, state from nutri_bot.food
                         where active and is_generic and superseded_by is null" > foods.tsv
Rules: concepts.txt ("alias_ru|regex over the FDC description|max foods"). Run: python3 gen.py
"""
import csv, re, sys, collections
foods=[]
for line in open('foods.tsv', encoding='utf-8'):
    src, ref, name, state = line.rstrip('\n').split('\t')
    foods.append((src, ref, name, state))
rows=[]; empty=[]; seen=set()
for raw in open('concepts.txt', encoding='utf-8'):
    raw=raw.strip()
    if not raw or raw.startswith('#'): continue
    parts=raw.split('|')
    ru=parts[0].strip(); limit=int(parts[-1]) if parts[-1].strip().isdigit() else 6
    rx='|'.join(parts[1:-1]) if parts[-1].strip().isdigit() else '|'.join(parts[1:])
    try: pat=re.compile(rx, re.I)
    except re.error as e: print('BAD', ru, rx, e); continue
    m=[f for f in foods if pat.search(f[2])]
    PEN=['dip','dressing','chips','brains','heart','liver','kidney','tongue','leaves','greens','juice','sauce','dried','stuffed','tots','pie','puree','baby','toddler','imported','infant','fast food','restaurant','with','and','canned','frozen','candied','sweetened','flavored','spread','salad','soup','fried','batter','breaded','mix','powder','oil']
    def score(f):
        name=f[2].lower(); pen=0
        for w in PEN:
            if re.search(r'\b'+w+r'\b', name) and not re.search(r'\b'+w, rx.lower()): pen+=1
        if re.search(r'\b[A-Z]{3,}\b', f[2]): pen+=2
        if 'nfs' in name or re.search(r'\b(raw|cooked|boiled|roasted|plain|whole)\b', name): pen-=0.5
        return (pen, len(f[2]), f[2], f[0])
    m.sort(key=score)
    pick=[]
    for want in (('raw','dry'),('cooked',)):
        c=[f for f in m if f[3] in want and score(f)[0] < 1]
        if c and limit>=3: pick.append(c[0])
    for f in m:
        if len(pick)>=limit: break
        if f not in pick: pick.append(f)
    pick.sort(key=lambda f:(len(f[2]), f[2]))
    if not pick: empty.append(ru)
    for f in pick[:limit]:
        k=(f[0],f[1],ru)
        if k in seen: continue
        seen.add(k); rows.append((f[0],f[1],ru,f[2]))
with open('food_alias_ru.csv','w',newline='',encoding='utf-8') as out:
    w=csv.writer(out, quoting=csv.QUOTE_MINIMAL, lineterminator='\n')
    w.writerow(['source','fdc_id','alias_ru','name_en'])
    for r in sorted(rows, key=lambda r:(r[2], r[3])): w.writerow(r)
print('rows', len(rows), 'distinct foods', len({(r[0],r[1]) for r in rows}), 'aliases', len({r[2] for r in rows}))
print('EMPTY', empty)
if len(sys.argv)>1:
    for r in rows:
        if r[2] in sys.argv[1:]: print(r)
