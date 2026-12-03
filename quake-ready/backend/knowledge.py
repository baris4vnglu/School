"""Knowledge base for the QuakeReady assistant.

Each entry is a question/answer pair; the assistant finds the closest entries with TF-IDF retrieval
(see backend/app.py). Sources: AFAD public guidance, Turkish Law 6306 (urban transformation),
the 2018 Turkish Building Earthquake Code (TBDY-2018) and general earthquake-safety practice.
Add entries here to teach the assistant something new — no retraining needed.
"""

KB = [
    {
        "q": "What should I do during an earthquake? Drop cover hold on",
        "a": "DROP, COVER, HOLD ON. Drop to your hands and knees next to a sturdy piece of furniture or an inside wall, "
             "cover your head and neck with your arms (or get under a strong table), and hold on until the shaking stops. "
             "Stay away from windows, glass, shelves and outside walls. Do not run outside while the ground is shaking and "
             "never use the lift or the stairs during shaking.",
    },
    {
        "q": "What should I do if I am outside or driving during an earthquake? street car",
        "a": "Outside: move to an open area away from buildings, walls, power lines, trees and street lights, then drop and protect your head. "
             "In a car: pull over somewhere safe (not under a bridge, overpass or power line), stop, keep your seat belt on and stay "
             "inside until the shaking stops. Afterwards drive carefully and watch for damaged roads and bridges.",
    },
    {
        "q": "What should I do right after the shaking stops? after earthquake first steps",
        "a": "1) Check yourself and others for injuries. 2) Put on shoes (broken glass). 3) If you smell gas, do not use switches or flames, "
             "turn off the gas at the meter and leave. 4) Turn off electricity if there is damage. 5) Leave the building by the stairs, "
             "not the lift, and go to your emergency assembly area. 6) Expect aftershocks and do not re-enter a damaged building. "
             "7) Use the phone only for emergencies — send SMS or use 'Ben İyiyim' on e-Devlet to tell family you are safe.",
    },
    {
        "q": "What if I am trapped under rubble? stuck debris",
        "a": "Stay calm and save your energy. Cover your mouth and nose with cloth against dust. Do not light a match or lighter (gas leaks). "
             "Do not shout continuously: tap on a pipe or wall in groups of three, or use a whistle, so rescuers can hear you. "
             "Shout only when you hear rescuers nearby. Move as little as possible so you do not raise dust or shift debris. "
             "If you have a phone, send an SMS with your location — messages get through when calls do not.",
    },
    {
        "q": "What emergency phone numbers should I know in Turkey? AFAD 112 number call",
        "a": "112 is the single emergency number in Turkey (ambulance, fire, police, AFAD all route through it). "
             "Save the AFAD Acil Çağrı app, which can send your location with one tap. After a big quake, keep calls short: "
             "networks overload, so SMS and the e-Devlet 'Ben İyiyim' (I'm OK) service are better for telling family you are safe.",
    },
    {
        "q": "What is an earthquake emergency kit? what goes in the bag, what to put in my emergency bag, supplies to pack, deprem çantası",
        "a": "Keep a bag near the exit with: water (about 4 litres per person per day for 3 days), long-life food, a torch and spare batteries, "
             "a battery or crank radio, a whistle, a first-aid kit, your regular medicines (one week), copies of ID and important papers in a "
             "waterproof bag, some cash, a power bank and charging cable, dust masks, work gloves, sturdy shoes, warm clothes, a blanket or "
             "foil emergency blanket, hygiene items, and baby/elderly/pet supplies if you need them. Check expiry dates every 6 months. "
             "Use the Emergency Kit tab to get a list sized for your household.",
    },
    {
        "q": "Where is my emergency assembly area? toplanma alanı meeting point",
        "a": "Every neighbourhood in Turkey has official emergency assembly areas (acil durum toplanma alanı), usually parks or open fields. "
             "Look yours up on e-Devlet: 'AFAD Acil Toplanma Alanı Sorgulama', or in the AFAD app. Agree with your family on this place "
             "AND a second meeting point outside the neighbourhood, in case phones do not work.",
    },
    {
        "q": "How do I make a family earthquake plan? household plan",
        "a": "Sit down with your household and decide: the safe spots in each room (next to sturdy furniture, inside walls); how to turn off "
             "gas, water and electricity; your assembly area and a second meeting point; one out-of-town contact everyone calls or texts; "
             "who picks up children from school and who helps elderly or disabled family members. Write it down, put it in the kit bag, and "
             "practise a drill twice a year.",
    },
    {
        "q": "How do I secure furniture at home? fix bookcase wardrobe anchor",
        "a": "Most injuries in moderate earthquakes come from falling objects, not collapse. Anchor tall furniture (wardrobes, bookcases, "
             "fridges) to the wall with L-brackets or straps, put heavy items on low shelves, use latches on kitchen cupboards, fix the TV and "
             "water heater, and move beds away from windows and away from under heavy shelves, mirrors or pictures.",
    },
    {
        "q": "Is my building safe? how do I know if my building is earthquake resistant",
        "a": "Only a structural engineer can tell you for certain, using concrete core samples, rebar scans and calculations. "
             "QuakeReady's Building Check gives a quick screening score from things you can see, similar to the street-survey methods "
             "used in Turkey to rank buildings for detailed checks. If your score is high risk, apply for an official risky-building "
             "assessment (riskli yapı tespiti) under Law 6306.",
    },
    {
        "q": "How do I apply for a risky building assessment? riskli yapı tespiti law 6306 urban transformation kentsel dönüşüm",
        "a": "Under Law 6306 (afet riski altındaki alanların dönüştürülmesi), any owner can apply — you do not need the other flat owners' "
             "permission. Apply to a lab/firm licensed by the Ministry of Environment, Urbanisation and Climate Change (list on the "
             "ministry's website and e-Devlet), or to your local Provincial Directorate. They take concrete samples and send a report; if the "
             "building is declared risky, it enters the urban transformation process (rent support, loan support for rebuilding). "
             "The cost of the assessment is paid by the applicant.",
    },
    {
        "q": "What is a soft story? zayıf kat ground floor shop open floor",
        "a": "A soft (or weak) story is a floor — usually the ground floor — that is much less stiff than the floors above, typically because "
             "it is an open shop, car park or lobby with few walls, or taller than the other floors. In an earthquake the damage concentrates "
             "there and the floor can collapse ('pancake'). It was one of the most common causes of collapse in 1999 and 2023 in Turkey.",
    },
    {
        "q": "Why is it dangerous to remove columns or walls in a shop? renovation tadilat cut column",
        "a": "Cutting, removing or drilling large holes in columns, beams or structural walls — often done to enlarge a ground-floor shop — "
             "removes part of the building's skeleton and can turn the ground floor into a soft story. It is illegal without an engineer's "
             "project and permit. If you see this in your building, report it to the municipality and get an engineer to check.",
    },
    {
        "q": "What are heavy overhangs cantilevers? çıkma balcony",
        "a": "Heavy overhangs (çıkma) are upper floors that stick out beyond the ground-floor footprint, common in Turkish apartment blocks "
             "to gain extra floor area. They add weight high up and create irregular load paths, which increases earthquake forces on the "
             "columns below.",
    },
    {
        "q": "What is a short column? kısa kolon windows band",
        "a": "A short column happens when part of a column is held by a wall or a ribbon window band so only a short piece is free to bend. "
             "That short piece takes much more force and tends to fail in a brittle, diagonal (X-shaped) crack. Look for horizontal window "
             "strips in basements or ground floors between columns.",
    },
    {
        "q": "What is pounding between buildings? adjacent buildings touching",
        "a": "Pounding is when two neighbouring buildings with no gap (or a small gap) between them hit each other during shaking. It is worst "
             "when their floors are at different heights, because the slab of one building hits the columns of the other.",
    },
    {
        "q": "Why does the construction year matter? building code 1998 2007 2018 regulation",
        "a": "Turkey's earthquake codes were updated in 1975, 1998, 2007 and 2018 (TBDY-2018). Buildings designed before the 1998 code "
             "generally have weaker detailing (fewer stirrups, smooth rebar, lower-strength concrete). Since 2000, building inspection "
             "(yapı denetimi) has been compulsory. A newer building is not automatically safe — workmanship and supervision matter — but "
             "on average the risk drops with each code.",
    },
    {
        "q": "Why does the soil type matter? ground fill liquefaction",
        "a": "Soft soil, river deltas, filled land and areas with a high water table amplify shaking and can liquefy, which tilts or sinks "
             "buildings even if the structure itself is fine. Rock or stiff soil shakes less. Your municipality's microzonation maps and the "
             "AFAD Turkey Earthquake Hazard Map (tdth.afad.gov.tr) give an idea for your area.",
    },
    {
        "q": "How do I check the earthquake hazard of my location? hazard map PGA zone",
        "a": "Use AFAD's Turkey Earthquake Hazard Map (tdth.afad.gov.tr): enter your address and it gives the expected peak ground "
             "acceleration (PGA) used by the 2018 code. The North Anatolian Fault (Marmara, Düzce, Erzincan), the East Anatolian Fault "
             "(Hatay, Kahramanmaraş, Malatya) and Western Anatolia (İzmir, Denizli, Aydın, Muğla) are the highest-hazard regions.",
    },
    {
        "q": "What cracks are dangerous? damage signs columns",
        "a": "Thin hairline cracks in plaster are usually cosmetic. Worrying signs are: diagonal or X-shaped cracks in columns or beams, "
             "crushed concrete or visible rebar at column ends, cracks wider than a few millimetres, doors and windows that suddenly stick, "
             "and floors that tilt. If you see these after a quake, leave the building and ask the municipality or AFAD for a damage "
             "inspection before going back in.",
    },
    {
        "q": "Should I buy earthquake insurance? DASK compulsory insurance",
        "a": "Yes — compulsory earthquake insurance (DASK, Zorunlu Deprem Sigortası) is required for residential buildings on registered land "
             "and is needed for title deed and utility contracts. It is cheap and covers the building up to a limit (not furniture). "
             "You can buy it from any insurance company or bank and check your policy on dask.gov.tr.",
    },
    {
        "q": "How do I prepare children for earthquakes? kids school",
        "a": "Practise 'drop, cover, hold on' as a game, show them the safe spots in each room, teach them their full name, parents' names and "
             "phone number, and the family meeting point. Ask the school about its emergency plan and who can pick your child up. "
             "Put a small whistle and a family photo in their school bag.",
    },
    {
        "q": "How do I prepare elderly or disabled family members? medicines wheelchair",
        "a": "Keep at least a one-week supply of their medicines and a written list of doses, doctors and conditions in the kit bag. "
             "Plan who will help them leave the building, keep glasses, hearing aids and mobility aids next to the bed, and tell neighbours "
             "and the building manager that someone may need help.",
    },
    {
        "q": "What about pets during an earthquake? dog cat",
        "a": "Add food and water for 3 days, a leash or carrier, and a photo of your pet to the kit. Pets often panic and run after a quake, "
             "so make sure they have a tag or microchip. Many emergency shelters accept pets only in carriers.",
    },
    {
        "q": "Is it true I should stand in a doorway or use the triangle of life?",
        "a": "No. Doorways in modern buildings are not stronger than other parts and the door can swing and hit you. The 'triangle of life' "
             "advice is not supported by AFAD or international rescue organisations. The recommended action is DROP, COVER, HOLD ON next "
             "to or under sturdy furniture.",
    },
    {
        "q": "Can earthquakes be predicted? forecast when will the Istanbul earthquake happen",
        "a": "No one can predict the exact time, place and size of an earthquake. Scientists can only estimate probabilities — for example, "
             "a large Marmara earthquake affecting Istanbul is considered highly likely in the coming decades. Ignore social-media "
             "'predictions' and spend that energy preparing your home and family.",
    },
    {
        "q": "What should I do about gas, water and electricity? turn off valve",
        "a": "Learn now where the main gas valve, water valve and electricity fuse box are and how to turn them off. After a quake, turn off the "
             "gas if you smell it or the building is damaged; do not turn it back on yourself — let the gas company do it. "
             "Earthquake-sensitive automatic gas shut-off valves are available and recommended.",
    },
    {
        "q": "How long should I stay out of my house after an earthquake? aftershocks go back home",
        "a": "Do not go back into a building with visible structural damage until engineers have inspected it — aftershocks can bring down "
             "buildings that survived the main shock. Strong aftershocks are most likely in the first days. If your building looks "
             "undamaged, go in only briefly to collect essentials and follow AFAD announcements.",
    },
]
