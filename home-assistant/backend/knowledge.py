"""Appliance rules: which settings fit which need.

The numbers come from this file, never from the AI model. The model reads the photo and
explains the steps; `recommend()` decides the temperature, spin, power and time, and every
setting carries the limits that `guard.py` uses to reject an unsafe answer.

The values are general household guidance. The clothing label and the appliance's own
manual always win.
"""

import re

LANGS = ("tr", "en")


def t(tr: str, en: str) -> dict:
    return {"tr": tr, "en": en}


# --------------------------------------------------------------------------- fields

APPLIANCES = {
    "washer": {
        "name": t("Çamaşır makinesi", "Washing machine"),
        "fields": {
            "fabric": {
                "label": t("Kumaş", "Fabric"),
                "default": "cotton",
                "options": {
                    "cotton": t("Pamuklu", "Cotton"),
                    "towel": t("Havlu / nevresim", "Towels / bedding"),
                    "synthetic": t("Sentetik / karışık", "Synthetic / mixed"),
                    "sport": t("Spor giysi", "Sportswear"),
                    "denim": t("Kot", "Denim"),
                    "wool": t("Yün", "Wool"),
                    "silk": t("İpek / hassas", "Silk / delicate"),
                    "down": t("Mont / kuş tüyü", "Down jacket"),
                },
            },
            "colour": {
                "label": t("Renk", "Colour"),
                "default": "coloured",
                "options": {
                    "white": t("Beyaz", "White"),
                    "coloured": t("Renkli", "Coloured"),
                    "dark": t("Koyu / siyah", "Dark / black"),
                },
            },
            "soil": {
                "label": t("Kirlilik", "Soil level"),
                "default": "normal",
                "options": {
                    "light": t("Az kirli", "Light"),
                    "normal": t("Normal", "Normal"),
                    "heavy": t("Çok kirli / lekeli", "Heavy / stained"),
                },
            },
            "load": {
                "label": t("Doluluk", "Load"),
                "default": "full",
                "options": {"half": t("Yarım", "Half"), "full": t("Dolu", "Full")},
            },
        },
    },
    "microwave": {
        "name": t("Mikrodalga", "Microwave"),
        "fields": {
            "task": {
                "label": t("İşlem", "Task"),
                "default": "reheat",
                "options": {
                    "reheat": t("Isıtma", "Reheat"),
                    "defrost": t("Buz çözme", "Defrost"),
                    "cook": t("Pişirme", "Cook"),
                },
            },
            "food": {
                "label": t("Yiyecek", "Food"),
                "default": "meal",
                "options": {
                    "meal": t("Pilav, makarna, ev yemeği", "Rice, pasta, home meal"),
                    "soup": t("Çorba / sulu yemek", "Soup / stew"),
                    "meat": t("Et / tavuk", "Meat / chicken"),
                    "vegetables": t("Sebze", "Vegetables"),
                    "bread": t("Ekmek / pizza", "Bread / pizza"),
                    "drink": t("Süt / içecek", "Milk / drink"),
                },
            },
            "grams": {
                "label": t("Miktar (gram)", "Amount (grams)"),
                "default": 300,
                "min": 50,
                "max": 2000,
            },
        },
    },
    "fridge": {
        "name": t("Buzdolabı", "Refrigerator"),
        "fields": {
            "goal": {
                "label": t("Amaç", "Goal"),
                "default": "everyday",
                "options": {
                    "everyday": t("Günlük kullanım", "Everyday use"),
                    "shopping": t("Büyük alışveriş yerleştirme", "Loading a big shop"),
                    "holiday": t("Tatile çıkıyorum", "Going on holiday"),
                    "saving": t("Elektrik tasarrufu", "Saving energy"),
                    "warm": t("Yeterince soğutmuyor", "Not cooling enough"),
                },
            },
            "fill": {
                "label": t("Doluluk", "How full"),
                "default": "normal",
                "options": {
                    "low": t("Az", "Low"),
                    "normal": t("Normal", "Normal"),
                    "full": t("Çok dolu", "Very full"),
                },
            },
            "room": {
                "label": t("Oda sıcaklığı", "Room temperature"),
                "default": "normal",
                "options": {
                    "cool": t("Serin (18°C altı)", "Cool (below 18°C)"),
                    "normal": t("Normal", "Normal"),
                    "hot": t("Sıcak (28°C üstü)", "Hot (above 28°C)"),
                },
            },
        },
    },
    "dishwasher": {
        "name": t("Bulaşık makinesi", "Dishwasher"),
        "fields": {
            "dishes": {
                "label": t("Bulaşık", "Dishes"),
                "default": "mixed",
                "options": {
                    "mixed": t("Karışık günlük", "Mixed everyday"),
                    "pots": t("Tencere / tava", "Pots and pans"),
                    "glass": t("Bardak / hassas cam", "Glasses / delicate"),
                    "baby": t("Biberon / hijyen", "Baby bottles / hygiene"),
                },
            },
            "soil": {
                "label": t("Kirlilik", "Soil level"),
                "default": "normal",
                "options": {
                    "light": t("Az kirli", "Light"),
                    "normal": t("Normal", "Normal"),
                    "heavy": t("Kurumuş / yağlı", "Dried-on / greasy"),
                },
            },
            "hurry": {
                "label": t("Süre", "Time"),
                "default": "no",
                "options": {"no": t("Acelem yok", "No hurry"), "yes": t("Hızlı bitsin", "Quick")},
            },
        },
    },
    "oven": {
        "name": t("Fırın", "Oven"),
        "fields": {
            "food": {
                "label": t("Yiyecek", "Food"),
                "default": "chicken",
                "options": {
                    "cake": t("Kek", "Cake"),
                    "cookies": t("Kurabiye", "Cookies"),
                    "pastry": t("Börek / poğaça", "Börek / pastry"),
                    "bread": t("Ekmek", "Bread"),
                    "pizza": t("Pizza", "Pizza"),
                    "chicken": t("Tavuk", "Chicken"),
                    "meat": t("Kırmızı et", "Red meat"),
                    "fish": t("Balık", "Fish"),
                    "vegetables": t("Sebze / patates", "Vegetables / potatoes"),
                },
            },
            "fan": {
                "label": t("Fan", "Fan"),
                "default": "no",
                "options": {
                    "no": t("Fansız (alt-üst)", "No fan (top + bottom)"),
                    "yes": t("Fanlı", "Fan"),
                },
            },
        },
    },
}

PROFILE_DEFAULTS = {"watts": 800, "water": "medium", "sensitive": False, "eco": False}


# --------------------------------------------------------------------------- words -> fields

# First match wins, so the more specific words come first. Used when no AI model is
# available, and to fill whatever the model left empty.
WORDS = {
    "washer": {
        "fabric": [
            ("wool", r"yün|kaşmir|kazak|\bwool|cashmere"),
            ("silk", r"ipek|saten|dantel|hassas|\bsilk|\blace|delicate"),
            ("down", r"kuş ?tüyü|şişme mont|\bmont|down jacket|puffer|parka"),
            ("denim", r"\bkot\b|denim|jean"),
            ("sport", r"\bspor|forma|eşofman|\bsport|jersey|gym"),
            ("towel", r"havlu|nevresim|çarşaf|yastık|towel|bedding|sheets|pillow"),
            ("synthetic", r"sentetik|polyester|naylon|karışık|synthetic|nylon|mixed"),
            ("cotton", r"pamuk|gömlek|tişört|t-shirt|cotton|shirt"),
        ],
        "colour": [
            ("dark", r"siyah|koyu|lacivert|black|dark|navy"),
            ("white", r"beyaz|white"),
            ("coloured", r"renkli|kırmızı|mavi|yeşil|colou?r|\bred\b|blue|green"),
        ],
        "soil": [
            ("light", r"az kirli|hafif kirli|bir kez giy|light(ly)? (soil|worn)|worn once"),
            ("heavy", r"çok kirli|leke|çamur|yağlı|stain|muddy|very dirty|greasy|heavily"),
        ],
        "load": [("half", r"yarım|az çamaşır|birkaç parça|half|few items")],
    },
    "microwave": {
        "task": [
            ("defrost", r"buz.{0,6}çöz|çözdür|donmuş|dondurulmuş|buzluktan|defrost|thaw|frozen"),
            ("cook", r"pişir|haşla|\bcook|steam"),
            ("reheat", r"ısıt|reheat|warm|heat"),
        ],
        "food": [
            ("soup", r"çorba|sulu yemek|soup|stew"),
            ("meat", r"tavuk|kıyma|köfte|\bet\b|\beti\b|chicken|mince|beef|meat"),
            ("bread", r"ekmek|pizza|börek|poğaça|bread|pastry"),
            ("drink", r"\bsüt|kahve|\bçay\b|içecek|milk|coffee|\btea\b|drink"),
            ("vegetables", r"sebze|brokoli|patates|bezelye|vegetable|broccoli|potato|peas"),
            ("meal", r"pilav|makarna|yemek|rice|pasta|meal|leftover"),
        ],
    },
    "fridge": {
        "goal": [
            ("holiday", r"tatil|yokum|seyahat|holiday|vacation|travel"),
            ("shopping", r"alışveriş|market|yerleştir|shopping|groceries"),
            ("warm", r"soğutmuyor|ılık|sıcak kal|bozul|not cool|too warm|not cold|spoil"),
            ("saving", r"tasarruf|fatura|elektrik|sav(e|ing)|energy|bill"),
        ],
        "fill": [("full", r"çok dolu|tıka basa|full"), ("low", r"boş|empty")],
        "room": [("hot", r"yaz\b|yazın|sıcak hava|sıcak oda|summer|hot (day|room|weather)")],
    },
    "dishwasher": {
        "dishes": [
            ("baby", r"biberon|bebek|hijyen|baby|bottle|hygien"),
            ("glass", r"bardak|kadeh|cam\b|glass"),
            ("pots", r"tencere|tava|tepsi|\bpots?\b|\bpans?\b|tray"),
        ],
        "soil": [
            ("heavy", r"kurumuş|yanık|yağlı|dried|burnt|greasy"),
            ("light", r"az kirli|light"),
        ],
        "hurry": [("yes", r"hızlı|acele|çabuk|quick|hurry|fast")],
    },
    "oven": {
        "food": [
            ("cookies", r"kurabiye|cookie|biscuit"),
            ("cake", r"\bkek|\bcake|muffin"),
            ("pastry", r"börek|poğaça|pastry|pie"),
            ("pizza", r"pizza|lahmacun|pide"),
            ("bread", r"ekmek|bread"),
            ("chicken", r"tavuk|hindi|chicken|turkey"),
            ("fish", r"balık|somon|levrek|çipura|fish|salmon"),
            ("vegetables", r"sebze|patates|vegetable|potato"),
            ("meat", r"\bet\b|kuzu|dana|rosto|beef|lamb|roast"),
        ],
        "fan": [("no", r"fansız|no fan"), ("yes", r"fanlı|turbo|\bfan\b|convection")],
    },
}

APPLIANCE_WORDS = [
    ("dishwasher", r"bulaşık|dishwasher|dishes"),
    ("microwave", r"mikrodalga|microwave"),
    ("fridge", r"buzdolab|dolap|dondurucu|fridge|refrigerator|freezer"),
    ("oven", r"fırın|\boven|\bbake"),
    ("washer", r"çamaşır|yıka|washing machine|laundry|\bwash"),
    # no appliance named: guess from the job ("coffee stain on a white shirt")
    ("microwave", r"ısıt|buz.{0,6}çöz|çözdür|reheat|warm up|defrost|thaw"),
    ("washer", r"leke|gömlek|kazak|tişört|pantolon|havlu|nevresim|stain|shirt|sweater|jeans|towel"),
    ("oven", r"pişir|roast"),
]


def lower(text: str) -> str:
    """Lower-case that also handles the Turkish dotted and dotless i."""
    return (text or "").replace("İ", "i").replace("I", "ı" if re.search("[çğıöşüÇĞİÖŞÜ]", text) else "i").lower()


def guess_appliance(text: str) -> str | None:
    text = lower(text)
    return next((name for name, rx in APPLIANCE_WORDS if re.search(rx, text)), None)


def read_needs(appliance: str, text: str) -> dict:
    """Pick field values out of a free-text request ("beyaz gömlekte kahve lekesi")."""
    text = lower(text)
    found = {}
    for field, choices in WORDS[appliance].items():
        for value, rx in choices:
            if re.search(rx, text):
                found[field] = value
                break
    if appliance == "microwave":
        m = re.search(r"(\d+(?:[.,]\d+)?)\s*(kg|kilo|gr?\b|gram|ml)", text)
        if m:
            n = float(m[1].replace(",", "."))
            found["grams"] = round(n * 1000 if m[2] in ("kg", "kilo") else n)
    return found


def clean_needs(appliance: str, *sources: dict) -> dict:
    """Merge need values (later sources win) and drop anything that is not a known option."""
    fields = APPLIANCES[appliance]["fields"]
    needs = {k: f["default"] for k, f in fields.items()}
    for source in sources:
        for key, value in (source or {}).items():
            field = fields.get(key)
            if not field or value in (None, ""):
                continue
            if "options" in field:
                if isinstance(value, str) and value in field["options"]:
                    needs[key] = value
            else:
                try:
                    needs[key] = int(min(max(float(value), field["min"]), field["max"]))
                except (TypeError, ValueError, OverflowError):
                    pass
    return needs


def clean_profile(profile: dict | None) -> dict:
    p = {**PROFILE_DEFAULTS, **{k: v for k, v in (profile or {}).items() if k in PROFILE_DEFAULTS}}
    try:
        p["watts"] = int(min(max(float(p["watts"]), 400), 1500))
    except (TypeError, ValueError, OverflowError):
        p["watts"] = PROFILE_DEFAULTS["watts"]
    if p["water"] not in ("soft", "medium", "hard"):
        p["water"] = "medium"
    p["sensitive"], p["eco"] = bool(p["sensitive"]), bool(p["eco"])
    return p


# --------------------------------------------------------------------------- rules


def setting(key, label, value, why, **limits) -> dict:
    """One recommended setting. `limits` (kind, min, max, number) are read by guard.py."""
    return {"key": key, "label": label, "value": value, "why": why, **limits}


#            light normal heavy  max   spin  max spin  programme
FABRICS = {
    "cotton":    (30, 40, 60, 60, 1200, 1600, t("Pamuklu", "Cotton")),
    "towel":     (40, 60, 60, 90, 1400, 1600, t("Pamuklu", "Cotton")),
    "synthetic": (30, 40, 40, 40, 1000, 1200, t("Sentetik", "Synthetics")),
    "sport":     (30, 30, 40, 40, 800, 1000, t("Spor / Sentetik", "Sports / Synthetics")),
    "denim":     (30, 30, 40, 40, 1000, 1200, t("Kot / Koyu renkler", "Jeans / Darks")),
    "wool":      (30, 30, 30, 30, 800, 800, t("Yünlü", "Wool")),
    "silk":      (30, 30, 30, 30, 600, 600, t("Hassas / Elde yıkama", "Delicates / Hand wash")),
    "down":      (30, 30, 40, 40, 800, 1000, t("Mont / Hassas", "Outdoor / Delicates")),
}  # fmt: skip

STAINS = [
    (r"\bkan\b|kan lekesi|\bblood", t(
        "Kan lekesi: önce **soğuk** suyla durulayın. Sıcak su lekeyi sabitler.",
        "Blood: rinse with **cold** water first. Hot water sets the stain.")),
    (r"kahve|çay leke|\bcoffee|tea stain", t(
        "Kahve/çay lekesi: soğuk suyla ıslatın, sıvı deterjanla ovup 15 dakika bekletin.",
        "Coffee/tea: wet with cold water, rub in liquid detergent and wait 15 minutes.")),
    (r"şarap|\bwine", t(
        "Şarap lekesi: ovmadan kağıt havluyla emdirin, soğuk suda bekletin, leke çıkarıcı ekleyin.",
        "Wine: blot without rubbing, soak in cold water, add stain remover.")),
    (r"\byağ(?!mur)|\boil\b|grease|greasy", t(
        "Yağ lekesi: üzerine bulaşık deterjanı damlatıp 10 dakika bekletin.",
        "Grease: put a drop of washing-up liquid on it and wait 10 minutes.")),
    (r"\bçim\b|\bgrass", t(
        "Çim lekesi: enzimli leke çıkarıcı sürüp 30 dakika bekletin.",
        "Grass: apply an enzyme stain remover and wait 30 minutes.")),
    (r"çamur|\bmud", t(
        "Çamur: önce kurutup fırçalayın, sonra yıkayın.",
        "Mud: let it dry, brush it off, then wash.")),
]  # fmt: skip


def washer(n, p, text):
    light, normal, heavy, max_temp, spin, max_spin, program = FABRICS[n["fabric"]]
    temp = {"light": light, "normal": normal, "heavy": heavy}[n["soil"]]
    why = t("Kumaş ve kirlilik için uygun sıcaklık.", "Suits this fabric and soil level.")
    if n["colour"] != "white" and temp > 40 and not p["sensitive"]:
        temp = 40
        why = t("Renkler solmasın diye 40°C'de tutuldu.", "Kept at 40°C so the colours do not fade.")
    if p["sensitive"] and max_temp >= 60:
        temp = 60
        why = t("Hassas cilt/bebek için 60°C hijyen sağlar.", "60°C gives hygiene for sensitive skin or a baby.")
    elif p["eco"] and n["soil"] != "heavy" and temp > 30:
        temp = 30 if temp == 40 else 40
        why = t("Tasarruf için bir kademe düşürüldü.", "One step lower to save energy.")

    max_temp = 90 if n["fabric"] in ("cotton", "towel") and n["colour"] == "white" else max_temp

    if n["fabric"] == "wool":
        soap = t("Yün deterjanı", "Wool detergent")
    elif n["fabric"] == "silk":
        soap = t("Hassas çamaşır deterjanı", "Delicates detergent")
    elif n["fabric"] in ("sport", "down"):
        soap = t("Sıvı deterjan, yumuşatıcısız", "Liquid detergent, no softener")
    elif n["colour"] == "white":
        soap = t("Beyazlar için toz deterjan", "Powder detergent for whites")
    else:
        soap = t("Renkli deterjanı", "Colour detergent")
    level = (n["soil"] == "heavy") + (p["water"] == "hard") - (p["water"] == "soft") - (n["load"] == "half") - (n["soil"] == "light")
    if n["fabric"] == "down":
        level = min(level, -1)
    dose = [t("az doz", "low dose"), t("normal doz", "normal dose"), t("yüksek doz", "high dose")][max(-1, min(level, 1)) + 1]

    settings = [
        setting("program", t("Program", "Programme"), program, t("Kumaş türüne göre.", "Matches the fabric.")),
        setting("temp", t("Sıcaklık", "Temperature"), t(f"{temp}°C", f"{temp}°C"), why, kind="temp", number=temp, max=max_temp),
        setting("spin", t("Sıkma", "Spin"), t(f"{spin} devir", f"{spin} rpm"),
                t("Kumaşı yormadan iyi sıkar.", "Spins well without stressing the fabric."), kind="spin", number=spin, max=max_spin),
        setting("detergent", t("Deterjan", "Detergent"),
                {lang: f"{soap[lang]}, {dose[lang]}" for lang in LANGS},
                t("Kirlilik, doluluk ve su sertliğine göre. Paketteki ölçüyü esas alın.",
                  "Based on soil, load and water hardness. Follow the measure on the pack.")),
    ]  # fmt: skip
    tips, warnings = [], [t("Etiketteki sıcaklık bundan düşükse etikete uyun.", "If the care label says a lower temperature, follow the label.")]
    tips += [tip for rx, tip in STAINS if re.search(rx, text)]
    if n["fabric"] == "denim" or n["colour"] == "dark":
        tips.append(t("Ters çevirip yıkayın, renk daha az solar.", "Wash inside out to protect the colour."))
    if n["fabric"] == "wool":
        warnings.append(t("Kurutma makinesine atmayın, düz sererek kurutun.", "Do not tumble dry; dry flat."))
    if n["fabric"] == "down":
        tips.append(t("Kurutmaya 2-3 tenis topu atın, dolgu topaklanmaz.", "Dry with 2-3 tennis balls so the filling does not clump."))
    if re.search(r"çamaşır suyu|ağartıcı|\bbleach", text):
        warnings.append(t(
            "Çamaşır suyunu tuz ruhu, sirke veya amonyakla ASLA karıştırmayın: zehirli gaz çıkar. Yün, ipek ve renklilerde kullanmayın.",
            "NEVER mix bleach with acid, vinegar or ammonia: it releases toxic gas. Do not use it on wool, silk or colours."))  # fmt: skip
    steps = [
        t("Cepleri boşaltın, fermuarları kapatın, renkleri ayırın.", "Empty pockets, close zips, sort the colours."),
        t("Çamaşırı sıkıştırmadan yerleştirin; üstte bir el boşluk kalsın.", "Load without packing; leave a hand's width on top."),
        t(f"Deterjanı ana yıkama (II) gözüne koyun: {soap['tr'].lower()}, {dose['tr']}.",
          f"Put detergent in the main wash (II) compartment: {soap['en'].lower()}, {dose['en']}."),
        t(f"Programı **{program['tr']}**, sıcaklığı **{temp}°C**, sıkmayı **{spin} devir** yapın.",
          f"Set **{program['en']}**, **{temp}°C** and **{spin} rpm**."),
        t("Başlat'a basın. Bitince bekletmeden çıkarıp asın.", "Press Start. Take the laundry out as soon as it ends."),
    ]  # fmt: skip
    return settings, steps, tips, warnings


# task -> food -> (power %, minutes for 250 g at 800 W)
MICROWAVE = {
    "reheat": {"meal": (80, 2.0), "soup": (100, 2.5), "meat": (70, 2.5), "vegetables": (80, 1.75), "bread": (50, 0.75), "drink": (100, 1.5)},
    "defrost": {"meal": (30, 4.5), "soup": (50, 5.0), "meat": (30, 4.5), "vegetables": (30, 3.5), "bread": (30, 1.5), "drink": (30, 5.0)},
    "cook": {"meal": (100, 5.0), "soup": (100, 4.0), "meat": (70, 5.5), "vegetables": (100, 3.5), "bread": (70, 2.0), "drink": (100, 1.5)},
}  # fmt: skip


def clock(minutes: float) -> str:
    seconds = max(15, round(minutes * 4) * 15)
    return f"{seconds // 60}:{seconds % 60:02d}"


def microwave(n, p, text):
    power, base = MICROWAVE[n["task"]][n["food"]]
    minutes = base * (n["grams"] / 250) ** 0.85 * 800 / p["watts"]
    time = clock(minutes)
    watts = round(p["watts"] * power / 100 / 10) * 10
    half = clock(minutes / 2)
    settings = [
        setting("power", t("Güç", "Power"), t(f"%{power} (≈{watts} W)", f"{power}% (≈{watts} W)"),
                t("Düşük güç buzu kenarları pişirmeden çözer.", "Low power thaws without cooking the edges.") if n["task"] == "defrost"
                else t("Dışı yanmadan içi ısınır.", "Heats the middle without burning the outside."),
                kind="power", number=power, max=min(100, power + 20), watts=p["watts"]),
        setting("time", t("Süre", "Time"), t(f"{time} dk", f"{time} min"),
                t(f"{n['grams']} g ve {p['watts']} W mikrodalga için.", f"For {n['grams']} g in a {p['watts']} W microwave."),
                kind="time", number=round(minutes * 60), max=round(minutes * 60 * 1.6) + 30),
    ]  # fmt: skip
    tips = [t("Kabın ortasını boş bırakıp yemeği kenara yayın, daha eşit ısınır.", "Spread food around the edge, leaving the middle empty, for even heating.")]
    warnings = []
    if re.search(r"folyo|metal|çatal|kaşık|alüminyum|\bfoil|metal|fork|spoon|aluminium|aluminum", text):
        warnings.append(t("Folyo ve metal koymayın: kıvılcım çıkar, yangın çıkabilir.", "No foil or metal: it sparks and can start a fire."))
    if re.search(r"yumurta|\beggs?\b", text):
        warnings.append(t("Kabuklu yumurta patlar. Haşlanmış yumurtayı da bütün ısıtmayın.", "Eggs in the shell explode. Do not reheat whole boiled eggs either."))
    if re.search(r"plastik|strafor|köpük|kapalı kap|plastic|styrofoam|sealed|closed container", text):
        warnings.append(t(
            "Yalnız \"mikrodalgaya uygun\" yazan kap kullanın, kapağı aralık bırakın. Strafor erir.",
            "Use only containers marked microwave-safe and leave the lid ajar. Styrofoam melts."))  # fmt: skip
    if n["food"] == "drink" or n["food"] == "soup":
        warnings.append(t("Sıvı birden taşabilir: önce karıştırın, içinde tahta kaşık bırakın.", "Liquids can boil over suddenly: stir first and leave a wooden spoon in."))
    if re.search(r"bebek|mama|biberon|baby|formula", text):
        warnings.append(t("Bebek maması/sütü mikrodalgada eşit ısınmaz, ağız yakabilir. Sıcak suda ısıtın.", "Baby milk heats unevenly and can burn. Warm it in hot water instead."))
    if n["task"] == "defrost":
        warnings.append(t("Çözülen eti hemen pişirin, yeniden dondurmayın.", "Cook thawed meat straight away; do not refreeze it."))
    elif n["food"] in ("meat", "meal"):
        warnings.append(t("Yemeğin ortası buhar çıkaracak kadar (74°C) ısınmalı.", "The middle must be steaming hot (74°C)."))
    steps = [
        t("Yemeği mikrodalgaya uygun kaba koyun, üstünü aralık bırakarak kapatın.", "Put the food in a microwave-safe dish and cover it loosely."),
        t(f"Gücü **%{power}** (≈{watts} W) yapın.", f"Set the power to **{power}%** (≈{watts} W)."),
        t(f"Süreyi **{time}** dakikaya ayarlayıp başlatın.", f"Set the time to **{time}** minutes and start."),
        t(f"Yaklaşık {half} dakikada durdurup karıştırın veya çevirin.", f"Stop at about {half} to stir or turn the food."),
        t("1-2 dakika dinlendirin, ortasını kontrol edin; gerekirse 30 saniye ekleyin.", "Let it stand 1-2 minutes, check the middle, add 30 seconds if needed."),
    ]  # fmt: skip
    return settings, steps, tips, warnings


def fridge(n, p, text):
    cold = n["fill"] == "full" or n["room"] == "hot" or n["goal"] in ("warm", "shopping")
    temp = 3 if cold else 4
    why = t("Sıcak oda veya dolu dolap için bir derece daha soğuk.", "One degree colder for a hot room or a full fridge.") if cold else t(
        "Gıda güvenliği için 4°C ve altı önerilir.", "4°C or below is advised for food safety.")
    settings = [
        setting("temp", t("Soğutucu", "Fridge"), t(f"{temp}°C", f"{temp}°C"), why, kind="celsius", number=temp, min=1, max=5),
        setting("freezer", t("Dondurucu", "Freezer"), t("-18°C", "-18°C"),
                t("Uzun saklama için standart sıcaklık.", "The standard temperature for long storage."), kind="celsius", number=-18, min=-26, max=-18),
    ]  # fmt: skip
    tips = [t(
        "Derece yerine 1-5 (veya 1-7) düğmesi varsa ortayı seçin; büyük sayı daha SOĞUK demektir.",
        "If there is a 1-5 (or 1-7) dial instead of degrees, start in the middle; a higher number is COLDER.")]  # fmt: skip
    warnings = [t("Sıcak yemeği ılıyınca, en geç 2 saat içinde dolaba koyun.", "Put hot food in once it is lukewarm, within 2 hours at most.")]
    if n["goal"] == "shopping":
        settings.append(setting("boost", t("Hızlı soğutma", "Fast cooling"), t("Açık (2-6 saat)", "On (2-6 hours)"),
                                t("Yeni yiyecekler diğerlerini ısıtmadan soğur.", "New food cools down without warming the rest.")))  # fmt: skip
        tips.append(t("Çiğ eti kapalı kapta en alt rafa, süt ürünlerini üst rafa koyun.", "Raw meat goes in a closed box on the lowest shelf, dairy on an upper shelf."))
    if n["goal"] == "holiday":
        settings.append(setting("holiday", t("Tatil modu", "Holiday mode"), t("Açık", "On"),
                                t("Soğutucu boşken az elektrik harcar, dondurucu çalışır.", "Uses little power with the fridge empty; the freezer keeps running.")))  # fmt: skip
        warnings.append(t("Tatil modunda soğutucu bölmesi ısınır: içindeki yiyecekleri boşaltın.", "The fridge section warms up in holiday mode: take the food out."))
    if n["goal"] == "saving":
        tips += [
            t("Duvarla arasında 5-10 cm bırakın, arka ızgarayı yılda iki kez süpürün.", "Leave 5-10 cm to the wall and vacuum the rear grille twice a year."),
            t("5°C'nin üstüne çıkarmayın: tasarruf eder ama yiyecek bozulur.", "Do not go above 5°C: it saves power but food spoils."),
        ]
    if n["goal"] == "warm":
        tips += [
            t("Kapı lastiğini deneyin: araya sıkıştırılan kağıt kolayca çıkıyorsa lastik değişmeli.", "Test the door seal: if a sheet of paper slides out easily, replace the seal."),
            t("Arka duvardaki hava kanalını yiyecekle kapatmayın.", "Do not block the air vent on the back wall."),
        ]
        warnings.append(t("24 saat sonra hâlâ 5°C üstündeyse servise haber verin, çabuk bozulan yiyecekleri yemeyin.", "If it is still above 5°C after 24 hours, call service and do not eat perishable food."))
    steps = [
        t(f"Soğutucuyu **{temp}°C**, dondurucuyu **-18°C** yapın.", f"Set the fridge to **{temp}°C** and the freezer to **-18°C**."),
        *([t("Hızlı soğutmayı açın, 2-6 saat sonra kapatın.", "Turn fast cooling on; turn it off after 2-6 hours.")] if n["goal"] == "shopping" else []),
        *([t("Çabuk bozulan yiyecekleri boşaltıp tatil modunu açın.", "Take out perishables and turn on holiday mode.")] if n["goal"] == "holiday" else []),
        t("Yiyecekler arasında hava geçecek boşluk bırakın.", "Leave gaps between items so air can move."),
        t("Bir bardak suya termometre koyup 12-24 saat sonra kontrol edin.", "Put a thermometer in a glass of water and check it after 12-24 hours."),
    ]  # fmt: skip
    return settings, steps, tips, warnings


def dishwasher(n, p, text):
    if n["dishes"] == "baby":
        program, temp, top = t("Hijyen / Yoğun", "Hygiene / Intensive"), 70, 75
        why = t("Yüksek sıcaklık hijyen sağlar.", "High temperature gives hygiene.")
    elif n["dishes"] == "glass":
        program, temp, top = t("Hassas / Cam", "Delicate / Glass"), 45, 50
        why = t("Düşük sıcaklık camın matlaşmasını önler.", "Low temperature stops glass going cloudy.")
    elif n["dishes"] == "pots" or n["soil"] == "heavy":
        program, temp, top = t("Yoğun", "Intensive"), 65, 75
        why = t("Kurumuş yağ için sıcak ve uzun yıkama gerekir.", "Dried-on grease needs a hot, long wash.")
    elif n["hurry"] == "yes" or n["soil"] == "light":
        program, temp, top = t("Hızlı 30-60 dk", "Quick 30-60 min"), 45, 70
        why = t("Az kirli bulaşık için yeterli.", "Enough for lightly soiled dishes.")
    else:
        program, temp, top = t("Eko 50°C", "Eco 50°C"), 50, 70
        why = t("Uzun sürer ama en az su ve elektriği harcar.", "Takes longer but uses the least water and power.")
    if p["eco"] and n["dishes"] == "mixed" and n["soil"] != "heavy" and n["hurry"] == "no":
        program, temp = t("Eko 50°C", "Eco 50°C"), 50
    salt = {"soft": t("Düşük", "Low"), "medium": t("Orta", "Medium"), "hard": t("Yüksek", "High")}[p["water"]]
    settings = [
        setting("program", t("Program", "Programme"), program, why),
        setting("temp", t("Sıcaklık", "Temperature"), t(f"{temp}°C", f"{temp}°C"), why, kind="temp", number=temp, max=top),
        setting("salt", t("Tuz ayarı", "Salt setting"), salt, t("Suyunuzun sertliğine göre. Kireç lekesini önler.", "Based on your water hardness. Prevents limescale.")),
    ]  # fmt: skip
    tips = [t("Büyük artıkları sıyırın ama ön yıkama yapmayın: deterjan kire tutunur.", "Scrape off leftovers but do not pre-rinse: detergent needs something to grip.")]
    warnings = []
    if re.search(r"ahşap|tahta|döküm|bıçak|kristal|teflon|wood|cast iron|knife|knives|crystal|non-?stick", text):
        warnings.append(t(
            "Ahşap, döküm demir, keskin bıçak ve kristali makineye koymayın. Teflon için üreticinin notuna bakın.",
            "Keep wood, cast iron, sharp knives and crystal out. Check the maker's note for non-stick pans."))  # fmt: skip
    if n["dishes"] == "baby":
        warnings.append(t("Yalnız \"makinede yıkanabilir\" yazan biberonları üst sepete koyun.", "Only put bottles marked dishwasher-safe in, on the top rack."))
    steps = [
        t("Artıkları sıyırın, filtreyi kontrol edin.", "Scrape the plates and check the filter."),
        t("Tencereleri alta ve ağzı aşağı, bardakları üst sepete dizin.", "Pots go face-down on the bottom rack, glasses on the top one."),
        t("Pervanelerin serbest döndüğünü elle kontrol edin.", "Spin the arms by hand to check that nothing blocks them."),
        t(f"**{program['tr']}** programını seçin ({temp}°C), deterjanı koyup başlatın.", f"Pick **{program['en']}** ({temp}°C), add detergent and start."),
        t("Bitince 10 dakika kapağı aralık bırakın, daha iyi kurur.", "Leave the door ajar for 10 minutes afterwards for better drying."),
    ]  # fmt: skip
    return settings, steps, tips, warnings


#           static °C, minutes, rack
OVEN = {
    "cake": (175, (35, 45)), "cookies": (180, (10, 15)), "pastry": (190, (25, 35)),
    "bread": (220, (25, 35)), "pizza": (240, (8, 14)), "chicken": (200, (45, 70)),
    "meat": (180, (60, 90)), "fish": (200, (15, 25)), "vegetables": (200, (30, 45)),
}  # fmt: skip


def oven(n, p, text):
    temp, (low, high) = OVEN[n["food"]]
    fan = n["fan"] == "yes"
    temp -= 20 if fan else 0
    rack = t("Üst orta", "Upper middle") if n["food"] == "pizza" else t("Orta", "Middle")
    mode = t("Fan", "Fan") if fan else t("Alt-üst ısıtma", "Top + bottom heat")
    settings = [
        setting("mode", t("Mod", "Mode"), mode, t("Fanlı pişirmede sıcaklık 20°C düşürülür.", "With the fan, the temperature is 20°C lower.")),
        setting("temp", t("Sıcaklık", "Temperature"), t(f"{temp}°C", f"{temp}°C"),
                t("Bu yiyecek için yaygın sıcaklık.", "The usual temperature for this food."), kind="temp", number=temp, min=temp - 40, max=min(temp + 30, 260)),
        setting("time", t("Süre", "Time"), t(f"{low}-{high} dk", f"{low}-{high} min"),
                t("Miktara göre değişir; alt sınırda kontrol edin.", "Depends on the amount; start checking at the lower end."), kind="time", number=high * 60, max=high * 90),
        setting("rack", t("Raf", "Rack"), rack, t("Isı her yandan eşit gelir.", "Heat reaches it evenly.")),
    ]  # fmt: skip
    tips, warnings = [], []
    if n["food"] == "cake":
        tips.append(t("İlk 25 dakika kapağı açmayın, kek söner.", "Keep the door shut for the first 25 minutes or the cake sinks."))
    if n["food"] == "chicken":
        warnings.append(t("Tavuğun en kalın yeri 74°C olmalı, suyu berrak akmalı.", "The thickest part of the chicken must reach 74°C and the juices run clear."))
    if temp > 220:
        warnings.append(t("Yağlı kağıt çoğunlukla 220°C'ye kadar dayanır, paketine bakın.", "Baking paper usually stands up to 220°C only; check the pack."))
    steps = [
        t(f"Modu **{mode['tr']}**, sıcaklığı **{temp}°C** yapıp 10-15 dakika ısıtın.", f"Set **{mode['en']}** and **{temp}°C**, preheat for 10-15 minutes."),
        t(f"Tepsiyi **{rack['tr'].lower()}** rafa koyun.", f"Put the tray on the **{rack['en'].lower()}** rack."),
        t(f"Zamanlayıcıyı **{low}** dakikaya kurun ve o anda kontrol edin.", f"Set the timer to **{low}** minutes and check then."),
        t(f"Gerekirse {high} dakikaya kadar uzatın.", f"Extend up to {high} minutes if needed."),
        t("Fırını kapatın, eldivenle çıkarıp 5 dakika dinlendirin.", "Turn the oven off, take the tray out with gloves and rest for 5 minutes."),
    ]  # fmt: skip
    return settings, steps, tips, warnings


RULES = {"washer": washer, "microwave": microwave, "fridge": fridge, "dishwasher": dishwasher, "oven": oven}


def recommend(appliance: str, needs: dict, profile: dict | None, text: str, lang: str) -> dict:
    """The settings, steps, tips and warnings for one appliance, in one language."""
    settings, steps, tips, warnings = RULES[appliance](needs, clean_profile(profile), lower(text))
    return {
        "settings": [{**s, "label": s["label"][lang], "value": s["value"][lang], "why": s["why"][lang]} for s in settings],
        "steps": [s[lang] for s in steps],
        "tips": [s[lang] for s in tips],
        "warnings": [s[lang] for s in warnings],
    }
