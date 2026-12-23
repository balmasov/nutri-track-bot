# Licences and coverage of food databases that could fill the "dishes" gap

Research date: 2026-12-23. Scope: sources that could add composite dishes (Indian, Middle Eastern, Eastern European, East Asian, Mexican) and US chain-restaurant items to an app that re-hosts the data (search API plus offline SQLite packs on every phone), refreshes weekly, is free today and may become commercial later.

Method: I read official licence pages, the datasets' own files and documentation, GitHub contents, and in several cases downloaded the data files to check what they contain and to look for licence notes inside them. Quotes are verbatim from the URL given. I did **not** contact anyone. Anything I could not confirm from a primary source is marked **UNVERIFIED**, with the contact that would settle it. This is a research summary, not legal advice. A lawyer should check the top 2–3 choices before anything ships commercially.

---

## 0. Summary

1. **UK CoFID 2021 (the GOV.UK Excel file)** is the best fit. It is under the Open Government Licence v3.0: commercial use is allowed, there is no ShareAlike, and you only need an attribution line. It has about 97 "Curry, …" dishes plus biryani, samosas, bhajis, pakoras, chow mein, sweet-and-sour, doner kebab, enchiladas and chilli con carne. Do **not** use the Quadram/FN-NBRI API or labelling dataset. Those are CC BY-NC-SA 4.0.
2. **MenuStat** is the only bulk source for US chains, but it stopped in **2018**: data years 2017 and 2018 only, 96 chains, 65,219 rows, last updated 2019. Its NYC Open Data copy has **no licence field**. NYC's Open Data law says public datasets are released "without … restrictions on their use", which supports using it, but nothing grants a licence explicitly. Also, **menustat.org now 301-redirects to an unrelated domain**, so never link to it from the app.
3. **INDB (Indian Nutrient Databank)**: **do not redistribute.** The GitHub repo has **no LICENSE file** (so all rights are reserved by default), and its main input, IFCT 2017, says it may not be "stored or reproduced in any electronic format for creating a product without the prior written permission of the National Institute of Nutrition".
4. **Australia (FSANZ)**: the licences conflict. The site-wide notice says CC BY 4.0. The AUSNUT 2023 PDF says CC BY 3.0 AU. A still-live "Data User Licence Agreement" page (updated Feb 2025) is based on **Attribution-ShareAlike 3.0 Australia** and explicitly defines the AFCD. AUSNUT 2023 has useful dishes (74 curries, 11 kebab wraps, dumplings, dim sims, laksa, sushi), but treat it as **unclear until FSANZ confirms**.
5. Other clean but small options: **Canadian Nutrient File 2026** (OGL–Canada; about 80% borrowed from USDA, so little new), the **Korean MFDS dish database** (data.go.kr metadata: "이용허락범위 제한 없음", i.e. no restriction on use), **Japan MEXT 8th edition** ("ご自由に利用して頂けます", i.e. free to use, citation required), **Sweden** (CC BY 4.0) and **Switzerland** (commercial use allowed with acknowledgment, but see the conflict noted below).
6. **No source found covers pelmeni or shawarma.** The closest are CoFID "Doner kebab in pitta bread with salad" and AUSNUT "Kebab wrap, meat, with salad, takeaway". The cleanest route for those dishes is recipe computation from USDA ingredients, using the app's own recipe engine.

---

## 1. MenuStat (NYC DOHMH, US restaurant chains)

**Where the data lives now:** NYC Open Data dataset `qgc5-ecnb`, "DOHMH MenuStat (Historical)": https://data.cityofnewyork.us/d/qgc5-ecnb (CSV export: `https://data.cityofnewyork.us/api/views/qgc5-ecnb/rows.csv?accessType=DOWNLOAD`). Also listed on data.gov: https://catalog.data.gov/dataset/dohmh-menustat-historical

**Metadata** (from the Socrata API, https://data.cityofnewyork.us/api/views/qgc5-ecnb.json, read 2026-12-23):
- `"license": null`, `"licenseId": null`, `"attribution": "Department of Health and Mental Hygiene"`.
- Description: *"MenuStat.org is an interactive online database of nutrition and menu information from top national restaurant chains. … A new year of data is added annually and individual menu items are linked over time with a unique ID … NYC DOHMH developed and maintains MenuStat, but it is hosted externally"*
- Custom fields: `"Update Frequency": "Historical data"`, `"Date Made Public": "5/10/2018"`. `rowsUpdatedAt` = 2019-02-04.
- data.gov shows "Access Level: public" and no licence.

**Coverage** (I queried the dataset directly): **65,219 rows; years 2017 (35,099) and 2018 (30,120); 96 distinct restaurants.** Columns: `Menu_Item_ID, Year, restaurant, Item_Name, Item_Description, Food_Category, Serving_Size(+unit, household), Calories, Total_Fat, Saturated_Fat, Trans_Fat, Cholesterol, Sodium, Potassium, Carbohydrates, Protein, Sugar, Dietary_Fiber`, the same values per 100 g (`*_100g`), plus flags `Kids_Meal, Limited_Time_Offer, Regional, Shareable`. Formats: CSV, JSON, XML, RDF via Socrata. Size is a few tens of MB as CSV (UNVERIFIED exact size). No rows contain "tikka", "korma" or "shawarma".

**Update cadence:** none. It is historical and frozen. A peer-reviewed paper (PMC8719240) notes DOHMH did not release a 2019 database. **menustat.org now returns `301` to an unrelated domain** (checked 2026-12-23).

**Terms of use / redistribution:**
- No dataset-level licence (see above).
- NYC Open Data Law, NYC Admin. Code §23-502(d), as reproduced by mirrors (https://nycadmincode.readthedocs.io/t23/c05/index.html; official: https://codelibrary.amlegal.com/codes/newyorkcity/latest/NYCadmin/0-0-0-204578): public data sets shall be made available *"without any registration requirement, license requirement or restrictions on their use"*; the City may require third parties to cite the source. I could only see this wording on mirrors and in search excerpts, so it is **UNVERIFIED against the current official text**.
- NYC Open Data terms say users also accept any additional terms set by the data providers. I could not load the full current terms page (nyc.gov/html/data/terms.html now returns 404; the overview page redirects). **UNVERIFIED.**
- The NYC.gov Terms of Use disclaimer (https://www.nyc.gov/home/terms-of-use.page): *"NYC.GOV AND ALL MATERIALS CONTAINED ON IT ARE DISTRIBUTED AND TRANSMITTED "AS IS" AND "AS AVAILABLE" WITHOUT WARRANTIES OF ANY KIND…"*

**Assessment:** probably redistributable. City law points to no restrictions, and US nutrition facts are factual data. But there is no explicit licence, the data is 6–7 years old (menus and recipes have changed), and restaurant names and item names are trademarks (use them only to describe the item, with no logos). Show "2018 data" prominently.
**To settle it:** email MenuStat@health.nyc.gov (contact listed by NCCOR, https://tools.nccor.org/css/system/105/; UNVERIFIED that the inbox is still monitored) or NYC Open Data via the portal's "Contact dataset owner" link.

---

## 2. UK CoFID (McCance & Widdowson's Composition of Foods Integrated Dataset)

**Primary page:** https://www.gov.uk/government/publications/composition-of-foods-integrated-dataset-cofid. Page last updated 19 March 2021. Files:
- `McCance_Widdowsons_Composition_of_Foods_Integrated_Dataset_2021..xlsx` (4.42 MB): https://assets.publishing.service.gov.uk/media/60538b91e90e07527df82ae4/McCance_Widdowsons_Composition_of_Foods_Integrated_Dataset_2021..xlsx
- User guide PDF (37 pp.): https://assets.publishing.service.gov.uk/media/60538e66d3bf7f03249bac58/McCance_and_Widdowsons_Composition_of_Foods_integrated_dataset_2021.pdf
- `CoFID_oldFoods.xlsx` (not reviewed in the 2015, 2019 or 2021 updates)

**Licence:** the GOV.UK page says *"All content is available under the Open Government Licence v3.0, except where otherwise stated"* and the user guide is marked *"© Crown copyright 2021"*. Neither the guide nor the Excel file contains any "otherwise stated" exception (I searched both).

**OGL v3.0 text** (https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/):
> "You are free to: copy, publish, distribute and transmit the Information; adapt the Information; exploit the Information commercially and non-commercially for example, by combining it with other Information, or by including it in your own product or application."
> "You must (where you do any of the above): acknowledge the source of the Information in your product or application by including or linking to any attribution statement specified by the Information Provider(s) and, where possible, provide a link to this licence; If the Information Provider does not provide a specific attribution statement, you must use the following: **Contains public sector information licensed under the Open Government Licence v3.0.**"
> "If you are using Information from several Information Providers and listing multiple attributions is not practical in your product or application, you may include a URI or hyperlink to a resource that contains the required attribution statements."
> "These terms are compatible with the Creative Commons Attribution License 4.0 and the Open Data Commons Attribution License…"
> Exemptions include "third party rights the Information Provider is not authorised to license".

There is no ShareAlike, so the data can sit next to ODbL (OFF) data in the same app. One residual risk: some CoFID values come from industry or retail data (the guide mentions industry-updated values). The OGL exemption for third-party rights the provider cannot license is a theoretical gap. I found no notice that excludes any CoFID rows.

**Not the same as the Quadram / FN-NBRI derivatives:**
- Food Labelling Dataset 2021 (https://fnnbri.quadram.ac.uk/labelling/): *"This Food Labelling dataset is licensed under CC BY-NC-SA 4.0."* … *"You may not use the material for commercial purposes."* … *"This license specifically does not permit any commercial use, including but not limited to: … Licensing or sublicensing of derivative works for commercial purposes"*. The page also says *"The McCance and Widdowson data can be downloaded free from the UK Government's website."*
- CoFID API (https://api.cofid.quadram.ac.uk/, docs at https://fnnbri.quadram.ac.uk/wp-content/uploads/2026/06/CoFID_API_Technical_Documentation.pdf): also CC BY-NC-SA 4.0 and needs an API key (summarised from search results; the API docs PDF was not opened, UNVERIFIED verbatim).
- **Rule: import only the GOV.UK xlsx. Never the Quadram API, the labelling dataset or its gap-filled values.**

**Content** (counted from the 2021 xlsx, sheet `1.3 Proximates`): **2,887 foods**. Dish groups: DR (vegetable dishes) 309, MR (meat dishes) 151, JR (fish dishes) 35, AS (cereal dishes) 48. Names containing "homemade": 558; "takeaway": 50; "retail, reheated": 19.
- Indian / South Asian: **97 names start with "Curry,"**. They include chicken tikka masala (retail, reheated), chicken korma (homemade), chicken tandoori (retail), vindaloo, balti, prawn madras (takeaway), lamb biryani, chicken biryani (takeaway), chick pea dhal. Also 49 bhajis, 10 pakoras, 4 samosas, 5 chapatis, 2 naans, 2 parathas, 1 dosa. Descriptions mention "Punjabi" 30 times, "Indian" 30, "Bangladeshi" 12, "Pakistani" 2.
- Chinese: chow mein ×3, sweet-and-sour ×6, spring rolls; 17 "Chinese" mentions in total.
- Other: Doner kebab in pitta with salad, doner meat only, chilli con carne ×3, enchiladas, chicken fajita, lasagne ×6, pizza ×8, sushi ×3.
- **Not present:** pelmeni, shawarma, jalfrezi, burritos, pad thai.

**Format / update cadence:** one xlsx with 14 sheets (proximates, inorganics, vitamins, fatty acids, etc.; values per 100 g edible portion, "Tr" = trace, "N" = significant but unknown). Updates are irregular: 2015, 2019, 2021, and nothing newer on GOV.UK as of 2026-12-23. A weekly refresh will almost always find no change.

**Nutrient definitions** (user guide 2021, verbatim):
- Carbohydrate: *"Total carbohydrate and its components, starch, total and individual sugars … and oligosaccharides, but not fibre, are wherever possible expressed as their monosaccharide equivalent. The values for total carbohydrate in the dataset have generally been obtained from the sum of analysed values for these components of 'available carbohydrate', contrasting with figures for carbohydrate 'by difference'…"*
- Energy: *"Calculated using the conversion factors: protein 4 kcal/g, fat 9 kcal/g, carbohydrate (available, expressed as monosaccharides) 3.75 kcal/g and alcohol 7 kcal/g."* (kJ: 17 / 37 / 16 / 29). Fibre contributes no energy.
- Converting to actual weights (labelling section): *"Total carbohydrate — Divide by 1.05 (unless it is known to be mainly starch or mainly oligosaccharide); Starch — Divide by 1.10; Sucrose and lactose — Divide by 1.05"*.
- Fibre: two columns. *"NSP (ENGFIB) Non-starch polysaccharides"* (Englyst) and *"AOAC fibre (AOACFIB) … include resistant starch and lignin in the estimation of total fibre"*. AOAC is the one comparable with USDA, but it is often missing for dishes.
- Edible portion: values are per 100 g edible portion. Foods with inedible parts are named "weighed with …" and carry an edible conversion factor (EDPOR).
- Protein uses food-specific nitrogen factors.

**To settle the residual question** (exceptions for third-party data): OHID / DHSC, the successor to PHE (the guide's contact, PHE.Enquiries@PHE.gov.uk, is a legacy PHE address; UNVERIFIED whether it still works). FN-NBRI (fn-nbri@quadram.ac.uk) compiles the data and can confirm which rows are industry-sourced.

---

## 3. INDB, the Indian Nutrient Databank (Vijayakumar, Dubasi, Awasthi, Jaacks 2024; Anuvaad Solutions)

**Repo:** the actual name has a trailing hyphen: https://github.com/lindsayjaacks/Indian-Nutrient-Databank-INDB- (I cloned it 2026-12-23). Files: `INDB.do, INDB.xlsx, README.md, UK_fct.xlsx, US_fct.xlsx, USDA_nrf.xlsx, Units.xlsx, recipes.xlsx, recipes_names.xlsx, recipes_servingsize.xlsx, recipe_links.xlsx`.
- **No LICENSE file, no licence badge, no licence section in the README.** Under GitHub's terms and copyright law, that means all rights are reserved. The only grant is GitHub's right for others to view and fork on GitHub.
- README on its main input: *"ICMR-NIN IFCT 2017 and 2004 - these must be requested from the original source"*. The UK ingredient data is *"from the 2021 version of the UK 'McCance and Widdowson's composition of foods integrated dataset'"* (144 ingredients). The US data is *"from the US Department of Agriculture's FoodData Central"* (54 ingredients). Recipes: *"490 recipes from: Khanna K… The Art & Science of Cooking… 378 recipes from: Raina U… Basic Food Preparation… 148 recipes from websites"*. `INDB.xlsx`: *"detailed nutritional data for 1,014 common recipes, with values presented per 100g and per serving size."*
- Neither `INDB.xlsx` nor the Anuvaad download contains any licence or copyright text (I checked the sheets and document properties).

**Anuvaad page** (https://anuvaad.org.in/indian-nutrient-databank/): calls it "an open-access database". Footer: *"© 2021 Anuvaad Solutions"*. Download: https://www.anuvaad.org.in/wp-content/uploads/2020/07/Anuvaad_INDB_2024.11.xlsx (1,014 recipes; columns energy_kj, energy_kcal, carb_g, protein_g, fat_g, freesugar_g, fibre_g, …). **No licence is stated.**

**Paper** (Curr Dev Nutr 2024;8(7):103790, https://pmc.ncbi.nlm.nih.gov/articles/PMC11277795/): *"This is an open access article under the CC BY license"*. That covers the **article**, not the database. The paper says *"All analysis codes and files are publicly and freely available on GitHub"* and *"This unique open-access resource can be used by researchers, the government, and the private and third sectors."* That is a statement of intent, not a licence. It does not mention any permission from NIN.

**Upstream restriction (IFCT 2017):** https://nin.res.in/ebooks/IFCT2017.pdf, copyright page, verbatim:
> "Copyright © 2017 by National Institute of Nutrition … The use and dissemination of the data in this book is encouraged. This publication can be reproduced for personal use with full acknowledgment of the source. However, no part of this publication can be stored or reproduced in any electronic format for creating a product without the prior written permission of the National Institute of Nutrition, Hyderabad."

INDB's recipe values are computed from IFCT ingredient values. A SQLite pack in a product would very likely count as "stored … in any electronic format for creating a product". The other upstreams are not a problem: UK CoFID is OGL, USDA FDC is public domain/CC0, and the USDA retention factors are public domain. The two cookbooks' recipes are copyrighted texts, but ingredient lists and quantities are mostly factual. Risk is low but not zero.

**Coverage that fills gaps** (checked in the Anuvaad xlsx): butter chicken, tandoori chicken/fish, mutton korma, paneer korma, fish tikka, mutton and vegetable biryani, 4 samosas, 7 dosas, 3 idlis, about 30 paneer dishes, about 49 "dal" names. It is excellent coverage for Indian dishes.

**Assessment: NOT redistributable today.** You would need (a) a licence from the INDB authors or Anuvaad and (b) written permission from NIN for the IFCT-derived values.
**Contacts:** NIN: nin@ap.nic.in and ifct2017@gmail.com (both printed in IFCT 2017). INDB: Lindsay Jaacks (University of Edinburgh, corresponding author on the paper) and Anuvaad Solutions via its website contact form.

---

## 4. Australia: AFCD Release 3 and AUSNUT 2023 (FSANZ)

**AFCD Release 3**: https://www.foodstandards.gov.au/science-data/food-nutrient-databases/afcd/data-files (page updated 23 Dec 2025). Six xlsx files (Food Details, Nutrient profiles, Recipes, Nutrient details, Food group information, Reference List) plus "About … Release 3.pdf". **1,588 foods**, 58–268 nutrients each. Mostly core foods; only a few dishes (4 "curry", 1 butter chicken, 8 pizza).

**AUSNUT 2023**: https://www.foodstandards.gov.au/science-data/food-nutrient-databases/ausnut/data-files (updated 25 Mar 2026). 16 xlsx files (a ZIP of 11.3 MB). **3,742 survey foods**, including dishes: 74 "curry", 4 tandoori (chicken commercial and homemade, lamb, prawn), 11 kebab wraps ("Kebab wrap, meat, with salad, takeaway"…), 11 dumplings, 2 dim sims, 2 laksa, 16 sushi, 9 tacos, 34 pizza, 35 burgers, 2 fried rice. None for butter chicken, korma, shawarma, pelmeni or biryani.

**Licence texts found (they conflict):**
1. Site-wide copyright page (https://www.foodstandards.gov.au/legal-policies/copyright):
   > "Unless expressly noted otherwise, material presented on this website is provided under a Creative Commons Attribution 4.0 Australia (CC BY 4.0) licence" (except the FSANZ logo and third-party material). "You may copy, distribute, transmit and adapt the material covered by the CC BY 4.0 licence for commercial and non-commercial purposes; but you must attribute the work in the following manner: **© Food Standards Australia New Zealand.** The attribution must not, in any way, suggest that FSANZ endorses you or your use of the work."
2. AUSNUT 2023, "About the foods and nutrients" PDF (https://www.foodstandards.gov.au/sites/default/files/2026-12/AUSNUT%202023%20-%20About%20the%20foods%20and%20nutrients.pdf):
   > "Information in this report is provided under a Creative Commons Attribution 3.0 Australia (CC BY 3.0) Licence, except for the Food Standards Australia New Zealand logo." "You may copy, distribute, transmit and adapt the material in this publication by the CC BY 3.0 licence for commercial and non-commercial purposes but must attribute the work in the following manner: © Food Standards Australia New Zealand. This attribution must not, in any way, suggest that FSANZ endorses you or your use of the work." "For more information, email information@foodstandards.gov.au."
   This covers "this report", not necessarily the xlsx files.
3. **Data User Licence Agreement** (https://www.foodstandards.gov.au/science-data/monitoringnutrients/afcd/datauserlicenceagreement, last updated 25 Feb 2025). It is **based on Attribution-ShareAlike 3.0 Australia**. The introduction says you may distribute *"any derivative work (i.e. new work based on this work) only under this licence"*, and clause 4B(a) says you may distribute a Derivative Work only if you apply this Licence Agreement to it. Its definitions cover the **Australian Food Composition Database (AFCD)**, AUSNUT 2007, AUSNUT 2011-13, NUTTAB 2010, the Australian Dietary Guidelines Database and the Nutrition Panel Calculator Database. **AUSNUT 2023 is not in that list.** Clause 4A(b) requires a copy of or link to the licence, the "Limitation of Data Statement", and a statement that the Work is based on Australian data and that *"Australia data may not be appropriate for use in other countries."* Clause 3A grants a *"worldwide, royalty-free, non-exclusive, perpetual"* licence. No clause forbids commercial use.
4. The AFCD Release 3 PDF and xlsx files contain **no licence text** (checked).

**Reading:** for AUSNUT 2023 the evidence points to CC BY (3.0 AU per its own PDF, 4.0 per the site), with **no ShareAlike**. For AFCD Release 3 it is **UNCLEAR**: the BY-SA agreement still explicitly names "AFCD", while the site default is CC BY 4.0. **UNVERIFIED. Ask FSANZ at information@foodstandards.gov.au** which licence covers (a) the AFCD Release 3 xlsx and (b) the AUSNUT 2023 xlsx, and whether the Data User Licence Agreement is retired.

**What ShareAlike would mean for the SQLite packs** (if the BY-SA agreement applies):
- A pack that contains AFCD rows, even converted, filtered, unit-mapped or merged, is a "Derivative Work". It could only be distributed under the same FSANZ agreement, with the licence link, the Limitation of Data Statement and the "Australian data" statement shipped in the app.
- If AFCD rows are merged into the same table or pack as ODbL data (OFF), you would need two incompatible ShareAlike licences on one database. ODbL requires a derivative database to be under ODbL, and BY-SA 3.0 AU-based terms require their own licence. That is not possible. Keep AFCD in a **separate pack or separate attached SQLite file**, distributed as a collection, with its own licence notice.
- Your own code and other data do not become ShareAlike, but any value you derive from AFCD (for example a recipe computed from AFCD ingredients) would.
- It does not block commercial use: the agreement is royalty-free and does not exclude commercial use. It only forces the open licence on the derived pack.

**Nutrient definitions** (AFCD "Nutrient details" xlsx):
- Energy is offered both with and without fibre: *"Energy = protein*17 + sugars*16 + other available carbohydrate (starch + dextrin + maltodextrin + …)*17 + fat*37 + dietary fibre*8 + alcohol*29 + sorbitol/mannitol/glycerol*16 + citric/malic/quinic acids*10 + lactic/acetic acids*15"*, with a note that *"the energy factors used in this equation are not consistent with those specified for the calculation of energy in Standard 1.2.8"*. Units are kJ.
- Carbohydrate: *"Available carbohydrate, with/without sugar alcohols"*. No by-difference value is the main one.
- Fibre: *"determined by the total dietary fibre method (Section 985.29 of the AOAC…)"*, which is comparable with USDA.
- Units: *"per 100 g of the analysed/edible portion"*. Values below the limit of reporting are reported as 0.

---

## 5. Other candidates

### 5a. French CIQUAL (ANSES)
- **Ciqual 2020** on data.gouv.fr (https://www.data.gouv.fr/datasets/5369a15fa3a729239d2065b7/), via the API: `"license": "fr-lo"`, i.e. **Licence Ouverte / Open Licence (Etalab)**. Its description says *"ATTENTION ce jeu de données est désormais mis à disposition via la plateforme recherche.data.gouv, dans une version actualisée qui ANNULE ET REMPLACE celle-ci."* ("this dataset is now provided via recherche.data.gouv in an updated version that cancels and replaces this one"). 3,484 foods, XLS and XML in FR and EN.
- **Ciqual 2025**: DOI 10.57745/RDMHWY (DataCite: "Table de composition nutritionnelle des aliments Ciqual 2025", updated 2025-11-19). Its DataCite description: *"Elle est disponible en libre accès, sous les formats Excel et xml."* ("freely accessible, in Excel and XML"). **DataCite `rightsList` is empty.** recherche.data.gouv.fr was "Maintenance in progress" and anses.fr was behind a bot check when I tried. **2025 licence: UNVERIFIED.** It was Licence Ouverte for 2020 and probably still is.
- Licence Ouverte 2.0 allows commercial reuse with attribution (source + date) and is compatible with CC BY / OGL. I did not re-read its text in this session: **UNVERIFIED verbatim.**
- Coverage: French dishes (quiche, cassoulet, couscous, paella; some "plat cuisiné" ready meals). **Coverage of Indian, Middle Eastern or Russian dishes: UNVERIFIED, likely small.** Updates are irregular: 2008, 2012, 2013, 2016, 2017, 2020, 2025.
- Nutrient definitions (**UNVERIFIED**, from memory of the Ciqual docs): "Glucides" are available carbohydrates; energy uses EU Regulation 1169/2011 factors (including fibre at 2 kcal/g, polyols 2.4, organic acids 3); fibre is AOAC. Per 100 g edible portion.
- Contact: ANSES Ciqual team via the contact form on ciqual.anses.fr.

### 5b. Canadian Nutrient File 2026 (Health Canada)
- https://open.canada.ca/data/en/dataset/1b6139bd-ed7e-4043-bc28-ff00e10f3109 (API: `license_title: "Open Government Licence - Canada"`, published 2026-05-14, frequency "as_needed"). CSV files plus an all-files ZIP.
- OGL–Canada (https://open.canada.ca/en/open-government-licence-canada): you are free to *"Copy, modify, publish, translate, adapt, distribute or otherwise use the Information in any medium, mode or format for any lawful purpose"*; attribution: *"Acknowledge the source of the Information by including any attribution statement specified by the Information Provider(s)…"*; default statement: **"Contains information licensed under the Open Government Licence – Canada."**
- Content: 5,993 foods, of which **4,798 carry a USDA NDB code**, so they are largely USDA-borrowed and add little beyond what the app already has. Gap dishes: butter chicken 2, pierogi 1, samosa 1, pad thai 1, chow mein 4, burritos 9, "fast food" 139 (mostly copied from USDA). No tikka, korma, tandoori or shawarma. Bilingual EN/FR names. 3,383 records were updated in 2026.

### 5c. Danish Frida (DTU Food)
- Version 5.5 (2025) per FAO (https://www.fao.org/food-composition/tables-and-databases/detail/(denmark--2024)-danish-food-composition-table/en). frida.fooddata.dk now redirects to fcdb.fooddata.dk, a JavaScript app I could not read. The DTU Orbit dataset record returned 403. The DTU page (https://food.dtu.dk/english/about-us/facilities-and-infrastructure/food-data-database-on-nutrients-in-food) states no licence.
- **Licence: UNVERIFIED.** About 1,000+ foods, mostly Danish staples, few target dishes. Contact: DTU National Food Institute, Frida team (address on fcdb.fooddata.dk; UNVERIFIED).

### 5d. Swiss Food Composition Database (FSVO / BLV)
- https://www.naehrwertdaten.ch/en/downloads/: *"Downloading is free of charge and the data may also be used for commercial purposes"*, *"subject to acknowledgment of the source."* No set wording is given.
- **Conflict:** the legal page (https://www.naehrwertdaten.ch/en/legal-information/) has the generic federal clause *"Written permission must be obtained in advance from the copyright holder before any material is reproduced."* The data-specific statement on the downloads page should prevail, but this is **UNVERIFIED for redistribution**.
- File: `Swiss_food_composition_database.xlsx`, **V 7.1 (01.07.2026)**, sheets Generic Foods / Branded foods / Sources / Nutrient codes, values "per 100g edible portion", 1,246 generic foods. Dishes: pizza (14 mentions), 2 lasagne, 2 curry, 1 kebab. A poor fit for the gaps.
- Contact: FSVO / BLV via naehrwertdaten.ch.

### 5e. Dutch NEVO (RIVM)
- The copyright page (https://www.rivm.nl/en/dutch-food-composition-database/access-nevo-data/nevo-online/copyright-and-disclaimer) gives this reference: *"Dutch Food Composition Database, NEVO-online version 2025/9.0, National Institute for Public Health and the Environment (RIVM). License: CC BY 4.0."*
- **Conflict:** the "Conditions of use NEVO-online 2025 dataset" PDF (https://www.rivm.nl/sites/default/files/2025-11/Conditions-of-use-NEVO-online-2025-dataset_0.pdf) returned 404 / an HTML page to me. According to search excerpts it says data may be used "only unchanged and stating the source and version number" and that users may not charge end users for access. That would block a paid tier. **UNVERIFIED verbatim.** Contact: nevo@rivm.nl (UNVERIFIED address, from search results).
- About 2,300 Dutch foods. Few target dishes.

### 5f. Open sources for Mexican, Indian and East Asian dishes
- **Korea, MFDS 식품영양성분 DB (the "음식", dishes, file):** https://www.data.go.kr/data/15100070/standard.do. Provider 식품의약품안전처 (Ministry of Food and Drug Safety). Formats XLS/XML/JSON/RDF/CSV. Updated "수시" (as needed); last modified 2026-12-01. Description: *"국민건강영양조사 음식별 식품재료량 자료집을 기반으로 산출한 음식의 영양성분 정보"* (nutrients of dishes, calculated from KNHANES per-dish ingredient amounts). The DCAT metadata for the related "식품의약품안전처_식품영양성분DB정보" (https://www.data.go.kr/biz/dcat/metadata/15127578.do) says `dct:rights` = **"이용허락범위 제한 없음"** (no restriction on scope of use). The dish file itself only links to the portal policy. **Row count and licence of file 15100070: UNVERIFIED.** Contact: MFDS, via the data.go.kr dataset inquiry. Good for Korean and East Asian dishes (bibimbap, kimchi stews, mandu dumplings, japchae, and so on).
- **Japan, MEXT 日本食品標準成分表（八訂）増補2023年** (Standard Tables of Food Composition in Japan, 8th revised edition, 2023 supplement): https://www.mext.go.jp/a_menu/syokuhinseibun/index.htm. *"食品成分データは、ご自由に利用して頂けます。"* ("the food composition data may be used freely") and *"論文、書籍及びアプリケーション等の二次利用をされたいときは、出典を明らかにするために、『日本食品標準成分表（八訂）増補2023年から引用（又は出典）』とご記載ください。"* ("for secondary use in papers, books, applications and so on, state the source as 'Cited from (or source:) Standard Tables of Food Composition in Japan (8th revised ed.), 2023 supplement'"). Commercial use is not mentioned explicitly. Excel, updated yearly ("202X" versions). **Dish coverage is UNVERIFIED** (a prepared-foods group exists, with a few dozen items: gyoza, shumai, curry roux dishes).
- **Mexico:** the "Tabla de composición de alimentos extendida 2019" (INCMNSZ, hosted by CONABIO SiAgroBD; doc https://siagro.conabio.gob.mx/nutricion/download/Detalles_tecnicos.pdf) has **3,928 records in 17 ingredient groups and no dishes group**. **No licence found: UNVERIFIED.** I found no primary source for the INSP "BAM" database. Contact: INCMNSZ Dirección de Nutrición / CONABIO.
- **India:** apart from INDB (§3), IFCT 2017 itself needs NIN written permission. I found no openly licensed Indian dish database.
- **Also clean, but few dishes:** Sweden (Livsmedelsverket), https://www.livsmedelsverket.se/en/about-us/open-data/food-composition-data/: *"The data is published under the Creative Commons Attribution 4.0 license."* About 2,500 foods, JSON API. Norway's Matvaretabellen is said to be CC BY 4.0 (UNVERIFIED; its about page returned 404).

---

## 6. How these differ from USDA FDC (the mapping you need)

The app currently stores USDA **1005 "Carbohydrate, by difference"** and normalises energy to kcal as 1008, then 2048, then 2047 (`docs/data/fdc-mapping.md`).

| Item | USDA FDC (SR Legacy / Foundation / FNDDS) | UK CoFID | AFCD / AUSNUT | IFCT 2017 / INDB | CIQUAL / EU (UNVERIFIED for Ciqual) |
|---|---|---|---|---|---|
| Carbohydrate | **By difference**: "the difference between 100 and the sum of the percentages of water, protein, total lipid (fat), ash, and alcohol"; *includes* total dietary fibre (FDC Foundation docs) | **Available**, sum of analysed sugars + starch (+ oligosaccharides), **as monosaccharide equivalents**, *excludes* fibre | **Available** carbohydrate (with or without sugar alcohols), by actual weight | Available (free sugars + starch); "by difference" also defined; INDB `carb_g` comes from IFCT | Available (EU definition), by weight |
| Converting to USDA-style carbs | n/a | carbs_by_weight ≈ CoFID_CHO / 1.05 (starch / 1.10); USDA-like by-difference ≈ that + AOAC fibre | ≈ available + TDF | ≈ available + TDF | ≈ available + fibre |
| Fibre | AOAC total dietary fibre (Foundation docs don't name the method; SR used AOAC 985.29/991.43, UNVERIFIED here) | Two columns: **NSP (Englyst)** and **AOAC fibre**. NSP is about 20–30% lower; use AOAC when present, else mark NSP as such | AOAC 985.29 TDF | TDF, enzymatic (AOAC-type) | AOAC |
| Energy factors | Atwater general 4/9/4 (2047) or **food-specific** (2048, Handbook 74); 1008 in SR/FNDDS | 4 / 9 / **3.75** (available CHO as monosaccharides) / alcohol 7; fibre 0 | kJ: protein 17, sugars **16**, other available CHO 17, fat 37, **fibre 8** (one variant), alcohol 29, polyols 16, organic acids 10/15 | kJ 17/37/17, **fibre 8**, alcohol 29 (Atwater, "1 kcal = 4.18 kJ") | 4/9/4, fibre 2, polyols 2.4, organic acids 3, alcohol 7 |
| Energy unit | kcal (1008), kJ (1062) | kcal and kJ | **kJ only**, convert ÷ 4.184 | kJ + kcal | kJ + kcal |
| Basis | "100-gram … basis of the edible portion" | per 100 g edible portion; "weighed with" foods + EDPOR | per 100 g analysed/edible portion | per 100 g, raw foods (dishes per 100 g cooked recipe) | per 100 g edible portion |
| Missing values | absent row | "N" = present, unknown; "Tr" = trace | blank = not analysed; < LOR = 0 | NA | "-" / "traces" / "<x" |
| Protein | N × food-specific factors | N × food-specific factors | N × food-specific factors | N × factors | N × 6.25 (EU) or specific |

**Mapping rules to adopt:**
- Store `carb_definition` per row (`by_difference` | `available_mono_eq` | `available_weight`) and convert when displaying. For a by-difference-like figure from CoFID: `CHO/1.05 + AOACFIB`. If AOAC fibre is missing, show available carbs and flag the row. Never add NSP silently.
- **Keep each source's own energy value.** Do not recompute it, but record `energy_basis`. Expect CoFID kcal to run about 2–5% below USDA for starchy dishes because of the 3.75 factor and zero energy for fibre. AFCD/IFCT energy includes 8 kJ/g for fibre.
- Map `Tr` to 0 with a trace flag, and `N` / blank to NULL (as the project's own conventions require: NULL for missing, never 0).
- Convert AFCD/AUSNUT kJ to kcal with ÷ 4.184 (IFCT uses 4.18; keep their kcal where given).
- The edible portion basis is the same everywhere. Drop or convert CoFID "weighed with" rows using EDPOR.

---

## 7. Ranked recommendation

| # | Source | Licence (exact name) | Redistribution in app packs? | Commercial use? | Attribution required (exact wording if specified) | ShareAlike? | Coverage that fills our gaps | Format / update | Risks |
|---|---|---|---|---|---|---|---|---|---|
| 1 | **UK CoFID 2021 (GOV.UK xlsx only)** | Open Government Licence v3.0 (© Crown copyright) | **Yes** | **Yes** | OGL default: "Contains public sector information licensed under the Open Government Licence v3.0." + link to the licence (no provider-specific wording found) | No | 97 curries (tikka masala, korma, tandoori, vindaloo, balti, madras), biryani, samosa, bhaji, pakora, chapati/naan/paratha, chow mein, sweet-and-sour, spring rolls, doner kebab, enchiladas, fajita, chilli con carne | 1 xlsx, 14 sheets; irregular updates (2015/2019/2021, none since) | Different carbohydrate definition (monosaccharide equivalents) and fibre (NSP vs AOAC); OGL third-party exemption; do **not** mix in Quadram NC-SA data |
| 2 | **MenuStat (NYC Open Data qgc5-ecnb)** | None stated (`license: null`); NYC Open Data Law §23-502(d) "without any … license requirement or restrictions on their use" (mirror text, **UNVERIFIED**) | **Unclear, probably yes** | Unclear, probably yes | None specified; dataset attribution field "Department of Health and Mental Hygiene" (suggest "Source: NYC DOHMH MenuStat, NYC Open Data") | No | 96 US chains, 65,219 items with per-100 g values | CSV/JSON via Socrata; **frozen** (2017–2018 data, last updated 2019) | Stale menus; chain trademarks; menustat.org domain now redirects elsewhere; confirm with MenuStat@health.nyc.gov |
| 3 | **AUSNUT 2023 (FSANZ)** | Creative Commons Attribution 3.0 Australia (per its PDF) / CC BY 4.0 (site default); data-file licence **UNVERIFIED** | Unclear, likely yes | Yes, per both CC BY statements | "© Food Standards Australia New Zealand." (must not imply endorsement) | No (if CC BY); the BY-SA agreement does not list AUSNUT 2023 | 74 curries, tandoori ×4, kebab wraps ×11, dumplings, dim sims, laksa, sushi ×16, tacos, burgers, pizza | 16 xlsx (11 MB ZIP); survey-cycle updates (2007, 2011-13, 2023) | Licence conflict; kJ only; Australian recipes; ask information@foodstandards.gov.au |
| 4 | **Korean MFDS food nutrient DB (dish file 15100070)** | data.go.kr "이용허락범위 제한 없음" (no restriction on use; seen on related dataset 15127578) | Likely yes (**UNVERIFIED** for the dish file) | Likely yes | Not specified (cite "식품의약품안전처 식품영양성분 데이터베이스") | No | Korean/East Asian dishes (mandu, stews, rice dishes) | XLS/CSV/JSON/XML; updated as needed (2026-12-01) | Korean-only names; per-100 g basis unconfirmed; confirm the licence on the dish file via data.go.kr inquiry |
| 5 | **Canadian Nutrient File 2026** | Open Government Licence – Canada | **Yes** | **Yes** | "Contains information licensed under the Open Government Licence – Canada." | No | Little: butter chicken ×2, pierogi, samosa, pad thai, chow mein ×4 (80% copies USDA) | CSV; "as needed" (2026 release) | Duplicates of USDA rows; low gap value |
| 6 | **Japan MEXT 8th ed. 2023 supplement** | No named licence; "ご自由に利用して頂けます" (free to use) | Likely yes | Not stated (**UNVERIFIED**) | "日本食品標準成分表（八訂）増補2023年から引用（又は出典）" ("Cited from (or source:) Standard Tables of Food Composition in Japan, 8th ed., 2023 supplement") | No | A few Japanese prepared foods (UNVERIFIED count) | Excel; yearly | Japanese-only; small dish set; commercial use not explicit (ask MEXT 食品成分 office) |
| 7 | **CIQUAL 2020 / 2025 (ANSES)** | Licence Ouverte / Open Licence (Etalab) (2020; **2025 UNVERIFIED**) | Yes (2020) | Yes (2020) | Source + date (Licence Ouverte; exact wording UNVERIFIED) | No | French dishes; little Indian, Middle Eastern or Russian (UNVERIFIED) | XLS/XML; irregular (2020, 2025) | 2025 licence unconfirmed; EU energy factors |
| 8 | **Swedish Food Agency DB** | Creative Commons Attribution 4.0 | Yes | Yes | Credit the Swedish Food Agency (Livsmedelsverket) | No | Few target dishes | JSON API; rolling | Low gap value |
| 9 | **Swiss FCDB V7.1** | No named licence; "the data may also be used for commercial purposes … subject to acknowledgment of the source" | Unclear (legal page asks for written permission to reproduce) | Yes | "acknowledgment of the source" (no wording) | No | Few dishes (pizza, lasagne) | xlsx; ~annual | Conflicting legal page |
| 10 | **AFCD Release 3 (FSANZ)** | **Conflict**: CC BY 4.0 (site default) vs FSANZ Data User Licence Agreement based on Attribution-ShareAlike 3.0 Australia (explicitly defines AFCD) | Unclear | Yes (either way) | "© Food Standards Australia New Zealand." + (if DULA) licence link, Limitation of Data Statement, "Australia data may not be appropriate for use in other countries." | **Possibly** | Few dishes (1,588 mainly core foods) | 6 xlsx; releases 2022/2023/2025 | If ShareAlike: separate pack, cannot merge with ODbL tables |
| 11 | **NEVO 2025/9.0 (RIVM)** | "License: CC BY 4.0" on the copyright page vs Conditions of use (unchanged data, no charging end users; **UNVERIFIED** verbatim) | Unclear | Unclear (no charging end users) | "Dutch Food Composition Database, NEVO-online version 2025/9.0, National Institute for Public Health and the Environment (RIVM). License: CC BY 4.0." | No | Few target dishes | Request-gated download; ~2-yearly | Conflicting terms; ask nevo@rivm.nl |
| 12 | **Danish Frida 5.5** | **UNVERIFIED** | Unclear | Unclear | Unknown | Unknown | Few target dishes | Web app; ongoing | No licence found |
| 13 | **Mexican "Tabla de composición de alimentos extendida 2019" (INCMNSZ/CONABIO)** | **UNVERIFIED** (none found) | Unclear | Unclear | Unknown | Unknown | Ingredients only, no dishes | Web/download; static | No licence; no dishes |
| 14 | **INDB (GitHub repo / Anuvaad xlsx)** | **None** (no LICENSE; "© 2021 Anuvaad Solutions"); upstream IFCT 2017 "no part … can be stored or reproduced in any electronic format for creating a product without the prior written permission of the National Institute of Nutrition" | **No** | **No** (without permission) | Cite Vijayakumar et al. 2024 (requested on the Anuvaad page) | n/a | Best Indian coverage (1,014 recipes: butter chicken, korma, tandoori, biryani, dosa, idli, samosa) | xlsx; one-off (Nov 2024) | Needs a licence from the authors **and** written permission from NIN (nin@ap.nic.in, ifct2017@gmail.com) |
| 15 | **Quadram/FN-NBRI CoFID API and Labelling dataset** | CC BY-NC-SA 4.0 | No (for a possibly commercial app) | **No** | Credit FN-NBRI / Quadram + licence link | **Yes** | Same foods as CoFID plus gap-filled values | API / xlsx | NC + SA; use the GOV.UK file instead |

**Suggested path:**
1. Import CoFID 2021 from GOV.UK now, with carbohydrate and fibre normalisation and the OGL attribution.
2. Import MenuStat as "US chains (2018 snapshot)" only after an email to NYC DOHMH confirms the terms. Until then, treat it as low-risk but unconfirmed.
3. Email FSANZ about AUSNUT 2023 and add it if they confirm CC BY.
4. Ask NIN and the INDB authors for permission. If they refuse, build Indian dishes, pelmeni and shawarma as **computed recipes** from USDA (public domain) and CoFID (OGL) ingredients, using published recipe proportions. Ingredient lists and amounts are facts, but cite the recipe sources.
5. Keep every source in its own table or pack with a `source` and `licence` column, so a ShareAlike or NC source can never leak into the ODbL (OFF) or OGL packs.
