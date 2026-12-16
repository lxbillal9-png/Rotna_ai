#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""আঞ্চলিক নমুনা-ডেটাবেস ভ্যালিডেটর। ব্যবহার: python3 tools/validate_samples.py
যাচাই: JSON বৈধতা, বাধ্যতামূলক ঘর, আত্মবিশ্বাস/যাচাই-অবস্থার সততা, ডুপ্লিকেট (ভাষার ভেতরে ও ভাষাভেদে), কমান্ড-টুল, গ্রুপ/টার্ন।
ব্যর্থ হলে exit code 1।"""
import json, re, sys, os, collections
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets', 'regional')
LANGS = ['sylheti', 'barishal', 'chattogram']
REQ = ['id','category','regional','standard','english','intent','alt_spellings','confidence','verification_status','verified','source']
CATS = {'greeting','sentence','qa','convo','emotion','phone','word'}
CONF = {'high','medium','low'}
TOOLS = {'open_app','open_url','press','scroll','read_screen','tap_text','type_text'}
def norm(s): return ' '.join(t for t in re.split(r'[\s\.,\?!।\-"\']+', s.lower()) if t)
errs = []; seen = {}; total = 0
for lg in LANGS:
    p = os.path.join(D, f'samples_{lg}.json')
    try: j = json.load(open(p, encoding='utf-8'))
    except Exception as e: errs.append(f'{lg}: JSON ত্রুটি {e}'); continue
    ids = set(); groups = collections.defaultdict(list)
    for s in j['samples']:
        total += 1
        for k in REQ:
            if k not in s or (isinstance(s[k], str) and not s[k].strip()): errs.append(f"{s.get('id')}: ঘর নেই/ফাঁকা '{k}'")
        if s['id'] in ids: errs.append(f"{s['id']}: ডুপ্লিকেট id")
        ids.add(s['id'])
        if s['category'] not in CATS: errs.append(f"{s['id']}: অচেনা category")
        if s['confidence'] not in CONF: errs.append(f"{s['id']}: অচেনা confidence")
        if s['verified'] and s['source'] != 'native_reviewed': errs.append(f"{s['id']}: যাচাই ছাড়া verified=true")
        if s['verified'] != (s['verification_status'] == 'verified'): errs.append(f"{s['id']}: verified/verification_status অমিল")
        n = norm(s['regional'])
        if n in seen: errs.append(f"{s['id']}: ডুপ্লিকেট নমুনা ({seen[n]}-এর সঙ্গে)")
        seen[n] = s['id']
        for a in s['alt_spellings']:
            if norm(a) == n: errs.append(f"{s['id']}: alt_spelling মূলের সমান")
        if 'command' in s:
            if s['command'].get('tool') not in TOOLS: errs.append(f"{s['id']}: অচেনা কমান্ড-টুল")
        if s['category'] == 'phone' and 'command' not in s: errs.append(f"{s['id']}: phone নমুনায় command নেই")
        if s.get('group'): groups[s['group']].append(s.get('turn'))
    for g, t in groups.items():
        if sorted(t) != list(range(1, len(t) + 1)): errs.append(f"{lg}/{g}: টার্ন ক্রম ঠিক নয় {t}")
    if not j.get('variants') or not j.get('stt_hints'): errs.append(f'{lg}: variants/stt_hints নেই')
    cat = collections.Counter(s['category'] for s in j['samples'])
    print(f"{lg}: {len(j['samples'])} নমুনা {dict(cat)}")
for lg in LANGS:
    j = json.load(open(os.path.join(D, f'{lg}.json'), encoding='utf-8')); print(f"{lg} মূল অভিধান: {len(j.get('entries', []))} এন্ট্রি")
print(f'মোট নমুনা: {total}')
if errs:
    print('ব্যর্থ:'); [print(' -', e) for e in errs]; sys.exit(1)
print('সব যাচাই পাস (JSON বৈধ, ডুপ্লিকেট নেই, কোনো নমুনা যাচাইকৃত দাবি করা হয়নি)')
