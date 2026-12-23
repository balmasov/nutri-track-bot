# Asian and Middle Eastern food composition databases with dish coverage: licence and fit review

Research date: 2026-12-23. Scope: can a free (possibly commercial later) calorie app copy each database to its own server, serve search results from it, and ship it in offline SQLite packs refreshed weekly?

Sources already covered elsewhere and not re-researched here: USDA FDC, OFF, CoFID, AUSNUT, India IFCT/INDB.

**Legend.** ✅ = verified from a primary source in this session (quoted, with URL). **UNVERIFIED** = not confirmed from a primary source; the contact that would settle it is named. No one was contacted.

**Access limits in this session.** These limits affect how much could be verified:
- data.go.kr, various.foodsafetykorea.go.kr and turkomp.tarimorman.gov.tr reset direct downloads (curl), so the Korean and Turkish files could not be opened. Their portal pages were read through a fetch tool.
- i.fnri.dost.gov.ph (Philippines) does not resolve from this environment.
- panganku.org (Indonesia) and pmc.ncbi.nlm.nih.gov return bot-check pages. For the Lebanese papers, Europe PMC full text was used instead.
- myfcd.moh.gov.my (Malaysia) shows a maintenance page "until March 2027".

---

## 1. Korea

### 1a. MFDS "전국통합식품영양성분정보(음식)표준데이터" (dish file), data.go.kr 15100070

- **Portal metadata (✅).** Source: https://www.data.go.kr/data/15100070/fileData.do and https://www.data.go.kr/data/15100070/standard.do?format=md
  - Provider: 식품의약품안전처 (MFDS).
  - Cost: "무료".
  - Formats: "XLS, XML, JSON, RDF, CSV" (also offered as an OpenAPI).
  - Update cadence (업데이트 주기): "수시" (as needed). The English page says data from the agencies is merged and published nationally at the start of each month.
  - Registered 2022-12-29. Modified 2026-12-01.
  - Keywords: "식품, 영양, 음식".
  - Description: dish nutrient values calculated from the 「국민건강영양조사 음식별 식품재료량 자료집」 (KNHANES recipe/ingredient-quantity compilation) together with the integrated DBs and the standard food composition tables.
- **Licence field (✅ that it is blank).** The dish dataset page shows only a link labelled "이용허락범위 안내" (to https://www.data.go.kr/ugs/selectPortalPolicyView.do). No 공공누리 (KOGL) type badge is attached.
  - The sister dataset 식품의약품안전처_식품영양성분DB정보 (15127578, the OpenAPI over the same MFDS nutrient DB) carries "이용허락범위 제한 없음" in its DCAT metadata: https://www.data.go.kr/biz/dcat/metadata/15127578.do (✅). It was issued 2024-04-11 and modified 2026-09-16.
- **Legal basis that applies anyway (✅ quotes):**
  - MFDS copyright policy, https://www.mfds.go.kr/wpge/m_34/de010803l001.do. It says materials MFDS made in its official duties, or holds all copyright in, can be used "별도의 허락 없이 이용이 가능합니다". Users must cite the source under Copyright Act Art. 37: "그 출처를 명시하여야 합니다". It also says: "공공누리가 부착되지 않은 자료들을 사용하고자 할 경우에는 게시물 등록 부서의 담당자와 사전에 협의한 이후에 이용하여 주시기 바랍니다."
  - data.go.kr FAQ, https://www.data.go.kr/odmc/trublMdat/faq/index.do. For public data under the Public Data Act, agencies "영리적 이용을 금지 또는 제한할 수 없습니다" unless another law or Art. 28(1) applies. Publishing public data for profit "영리적 이용 행위로써 허용된다고 할 것이나" where no third-party copyright exists.
  - Portal policy, https://www.data.go.kr/ugs/selectPortalPolicyView.do, Art. 8②: agencies "공공누리 유형을 부착하여 … 이용허락 범위를 표시해야 한다". This dataset does not show one.
- **Fields (✅ from the standard-data spec):**
  - Food code and name; data category (데이터구분); origin; four category levels; representative food.
  - 영양성분함량 기준량 (reference quantity). Sample rows show "100g" and "100ml", so the basis is mixed: 흰죽 = 100 ml, 흑임자죽 = 100 g, 훠궈_소고기 = 100 g. You must normalise ml rows.
  - Nutrients: energy (kcal), water, protein, fat, ash, carbohydrate, sugars, fibre, Ca, Fe, P, K, Na, vitamin A (μg RAE), retinol, β-carotene, B1, B2, niacin, C, D, cholesterol, SFA, trans fat.
  - Also: serving size reference, food weight, maker, data-generation method, date, and source (sample rows cite 식품의약품안전처 and 농촌진흥청 국가표준식품성분표).
- **Language (✅).** Korean names only; no English name column.
- **Row count: UNVERIFIED.** The file could not be downloaded (connection reset) and the portal does not state it. Settle by downloading the CSV from a browser, or ask the MFDS dataset contact listed on the data.go.kr page (문의 → 담당부서).
- **Nutrient definitions: UNVERIFIED.** The carbohydrate definition is probably "by difference" and energy is kcal only, with no kJ. Settle with the MFDS 식품영양성분 DB team via various.foodsafetykorea.go.kr (문의).
- **Dish examples relevant to US users.** Sample rows were seen (porridges, rice, 훠궈). The dish set derives from KNHANES recipes, so it covers Korean home and restaurant dishes such as 비빔밥, 김밥, 만두, 볶음밥, 짜장면 and 라면. **UNVERIFIED** until the file is opened.
- **Verdict.**
  - Copy to server and serve: **likely yes.** It is public data from a government body, and the Public Data Act bars restricting commercial use.
  - Offline packs and commercial use: **likely yes**, with attribution "출처: 식품의약품안전처 식품영양성분 데이터베이스(전국통합식품영양성분정보(음식)표준데이터), data.go.kr".
  - ShareAlike: none.
  - Residual risk: no explicit KOGL badge. Get a one-line written confirmation from MFDS before shipping packs.
- **Site footer (✅).** K-FIND (https://various.foodsafetykorea.go.kr/nutrient/) says "COPYRIGHT ⓒ MINISTRY OF FOOD AND DRUG SAFETY. ALL RIGHTS RESERVED." It shows update notice no. 79, dated 2026-12-23, so updates run roughly weekly. That boilerplate does not override the Public Data Act, but it is another reason to get written confirmation.

### 1b. KNHANES dish data (KDCA, 국민건강영양조사 음식별 식품재료량 자료집)

- **Licence UNVERIFIED.** Raw KNHANES data is released after registration on knhanes.kdca.go.kr. The exact clauses of the user pledge (redistribution, commercial use) could not be retrieved.
- **Recommendation.** Do not use KNHANES directly. Use the MFDS dish file (1a), which is MFDS's published derivative of it.
- **Contact.** KDCA 국민건강영양조사 (knhanes.kdca.go.kr Q&A).

### 1c. RDA 국가표준식품성분표 / 국가표준식품성분 DB (농촌진흥청)

- **What it is (✅).** Version 10.4 (April 2026): "식품 3,366점에 대한 130종 영양 성분 정보 약 30만 5,000건", downloadable from koreanfood.rda.go.kr (https://m.korea.kr/briefing/pressReleaseView.do?newsId=156789032).
  - It has been updated yearly since 2019 (https://rda.go.kr/webzine/2025/10/sub_13.html).
  - It is mostly raw and processed ingredients, not dishes.
  - The press release itself is KOGL Type 1, but that label covers the press text, not the DB.
- **Licence of the DB file: UNVERIFIED.** koreanfood.rda.go.kr returned 503.
- **RDA copyright policy (✅, https://rda.go.kr/datacprprot.do):**
  - "농촌진흥청이 저작재산권의 전부를 보유한 저작물의 경우에는 저작권법 제24조의2(공공저작물의 자유이용)에 따라 별도의 이용허락 없이 자유이용이 가능합니다"
  - "어느 유형이든 출처(해당 공공기관명과 누리집(홈페이지) URL …)는 반드시 표시하여야 함"
- **Dish relevance.** Low on its own. RDA rows already flow into the MFDS integrated DB and dish file.
- **Contact.** RDA 국립식량과학원 농식품자원부 (koreanfood.rda.go.kr 문의).

---

## 2. Japan: MEXT 日本食品標準成分表（八訂）増補2023年

- **Licence (✅):**
  - https://www.mext.go.jp/a_menu/syokuhinseibun/index.htm: "食品成分データは、ご自由に利用して頂けます。" For papers, books and apps, cite as "日本食品標準成分表（八訂）増補2023年から引用（又は出典）".
  - Q&A 1-11 (https://www.mext.go.jp/content/20230428-mxt_kagsei-index_020.pdf, downloaded). Question: 「日本食品標準成分表から、書籍やアプリ等を作成する場合、文部科学省の許可が必要でしょうか。」 Answer: 「…成分表の一部又は全部利用に関する許諾等の手続きは不要としています。利用者においては、データの出典名として『八訂成分表』を読者・ユーザー等に分かるように明示する等、利用者間で混乱の無いよう適切な利用に配慮いただくようお願いします。」
  - Commercial use is not named explicitly, but no permission is needed for books or apps, which are usually sold. Redistribution is not restricted. There is no ShareAlike.
- **Latest edition (✅).** 増補2023年 is still the current edition. The data Excel files were re-issued 2026-03-27 with an erratum (正誤表, 令和8年3月27日). No 九訂 (9th edition) is announced on the page. Source: https://www.mext.go.jp/a_menu/syokuhinseibun/mext_00001.html
- **Format (✅).** Excel (main table plus amino acid, fatty acid and carbohydrate tables) and PDF. I downloaded `20260327-mxt_kagsei-mext-000029402_02.xlsx`:
  - The sheet 表全体 has **2,538 foods**.
  - Group **18 調理済み流通食品類** (prepared dishes) has **55** items: 和風 18, 洋風 28, 中国料理 8, 韓国料理 1.
  - Group 18 examples: ぎょうざ (gyoza), しゅうまい, 春巻き, チャーハン (fried rice), 麻婆豆腐, 酢豚, 八宝菜, 中華ちまき, 親子丼の具, 牛飯の具, お好み焼き, とりから揚げ (karaage), チキン/ビーフ/ポークカレー, 肉じゃが, とん汁, えびフライ, コロッケ, ハンバーグ, もやしのナムル.
  - Many other cooked forms sit in the base groups, such as ゆで (boiled) and 焼き (grilled). Ramen appears only as noodles (中華めん) and instant/cup noodles, not as a bowl dish.
- **Language (✅).** Japanese names only in the 8th edition. English Excel files exist only for the 7th edition (2015) on the MEXT English pages, according to the search results checked.
- **Nutrients (✅ from file headers and Q&A):**
  - Per 100 g edible portion.
  - Energy in both **kJ and kcal** (ENERC, ENERC_KCAL), calculated with component-specific factors.
  - Protein: PROTCAA (amino-acid based) and PROT- (N×factor).
  - Fat: FATNLEA (TAG equivalent) and FAT-.
  - Carbohydrate: **CHOAVLM** (available, monosaccharide equivalent), **CHOAVL** (available, by mass), **CHOAVLDF-** (available, by difference), **FIB-**, POLYL, and **CHOCDF-** (total carbohydrate by difference, the USDA-comparable figure). Also OA, ASH, minerals, vitamins and NACL_EQ.
  - INFOODS tagnames are included in the file.
  - Energy is **not** comparable to USDA Atwater-general values. MEXT 8th edition energy is based on available carbohydrate, amino-acid protein and TAG fat, so it tends to read lower. Store CHOCDF- as "carbohydrate" and keep the energy provenance.
- **Update cadence.** Irregular supplements (増補), with the last major one in 2023 and errata in 2026.
- **Verdict.** Server **yes**; offline packs **yes**; commercial **yes**, in practice (no permission procedure). Attribution: "日本食品標準成分表（八訂）増補2023年（文部科学省）". Dish count is small (55 plus cooked basics).

---

## 3. Taiwan: TFDA 食品營養成分資料集 (data.gov.tw 8543)

- **Portal metadata (✅).** Source: https://data.gov.tw/dataset/8543
  - Provider: 衛生福利部食品藥物管理署.
  - Licence (授權方式): "**政府資料開放授權條款-第1版**".
  - Cost: "免費".
  - Update cadence (更新頻率): "**每3月**" (quarterly).
  - Metadata updated 2026-10-05.
  - Formats: CSV, JSON, XML, each as a ZIP (e.g. https://data.fda.gov.tw/data/opendata/export/20/csv).
- **Licence text (✅, https://data.gov.tw/license):**
  - Art. 2(1): "授權使用者不限目的、時間及地域、非專屬、不可撤回、免授權金進行利用", including "重製、散布" and "開發各種產品或服務型態之衍生物".
  - Art. 2(2): "使用者得再轉授權他人為前項之利用。"
  - Art. 3(2): users must credit the provider per the 顯名聲明. Art. 3: "未盡顯名標示義務者，視為自始未取得開放資料之授權。" Attribution is therefore a hard condition.
  - Art. 4(2): "本條款與「創用CC授權 姓名標示 4.0 國際版本」相容". This means CC BY 4.0-compatible, with **no ShareAlike**.
  - Attribution template: 「提供機關／單位 [年份] [開放資料釋出名稱與版本號]」 plus a statement that the data is released under the Open Government Data License, with a link. For example: "衛生福利部食品藥物管理署 2026 食品營養成分資料集 (data.gov.tw/dataset/8543)，依政府資料開放授權條款第1版釋出 https://data.gov.tw/license".
- **File inspected (✅, downloaded 2026-12-23).** `20_2.csv` is 66.5 MB, dated 2026-10-05.
  - Long format: 230,152 rows covering **2,213 foods**, with 2,116 "樣品基本資料" (sample basic data) rows and 97 "樣品平均值" (sample average) rows.
  - Columns: 食品分類, 資料類別, 整合編號, 樣品名稱, 俗名, **樣品英文名稱**, 內容物描述, 廢棄率, 分析項分類, 分析項, 含量單位, **每100克含量**, 樣本數, 標準差, 每單位含量, 每單位重, 每單位重含量.
  - **1,772 of 2,213 foods have an English name.**
  - Category **加工調理食品及其他類** (processed and prepared foods) has 316 items. 糕餅點心類 (pastries and snacks) has 116.
- **Dish examples (✅ from file).** 小籠包 "Small meat bun", 冷凍豬肉熟水餃 "Dumpling: pork, cooked", 溫州餛飩 "Wonton", 冷凍蝦仁炒飯 "Fried rice", 拉麵 "Noodle: Ramen" (noodle only), 廣東粥 "Cantonese congee", 叉燒包, 燒賣, 豬肉鍋貼, 蚵仔煎, 肉圓, 肉粽, 韭菜盒子, 天婦羅, 泡麵, 珍珠奶茶 (3 sugar levels). There are no full restaurant plates such as 牛肉麵 or 滷肉飯, and no pho, pad thai or shawarma.
- **Nutrients (✅ computed from file):**
  - 總碳水化合物 = 100 − water − protein − fat − ash. This is **total carbohydrate by difference, including fibre**, the same as USDA "Carbohydrate, by difference". 紅肉甘藷 (sweet potato) checks out: 25.4 vs 25.5 calculated.
  - Energy: kcal only. Two values are given, 熱量 and 修正熱量 (adjusted energy). The factor sets are **UNVERIFIED**; settle with the TFDA 食品組 dataset contact on data.gov.tw.
  - The file also has 糖質總量, 膳食纖維, fatty acids, amino acids, vitamins and minerals.
- **Verdict.** Server **yes**; offline packs **yes**; commercial **yes**; ShareAlike **no**. Attribution is mandatory and must be shown in the app.

---

## 4. Singapore: HPB SG FoodID (formerly "Energy & Nutrient Composition of Food")

- **Licence (✅).** Terms PDF downloaded from https://file.go.gov.sg/termsofuse-hpbsgfoodid.pdf. The site is https://pphtpc.hpb.gov.sg/web/sgfoodid.
  - §10: "The Health Promotion Board ("HPB") grants you a worldwide, perpetual, royalty-free, non-exclusive licence to use the Data … You can use, access, download, copy, distribute, transmit, modify, and adapt the Data, or any derived analyses or applications, whether commercially or non-commercially ("Use")."
  - §10 limits: the licence excludes personal data, third-party rights HPB cannot license, and patents, trademarks and designs. Also: "You must not Use the Data in a way that suggests any official status or that HPB endorses you".
  - §11 attribution: "You must include in your products, applications or websites that Use the Data, a conspicuous notice acknowledging the source of the datasets and including a link to the most recent version of this Licence." HPB gives this example notice: "Contains information from Singapore Food Insights Database (SG FoodID) accessed on {date} from Health Promotion Board which is made available under the terms found at https://pphtpc.hpb.gov.sg/web/sgfoodid …" There is also an indemnity clause.
  - Caveat: §6 (website IP) says "no part of The Website may be reproduced or reused for any commercial purposes whatsoever without our prior written permission". The §10 data licence covers the "Data". The site front page says HPB may amend the terms.
- **Coverage (✅, from the site's own public JSON backend `https://pphtpc.hpb.gov.sg/bff/v1/food-portal/foods`, a handful of queries):**
  - Facet counts: "Freshly Prepared" 2,039; "Composite" 1,993; "Generic" 2,690. Category tree includes "Rice-based dishes", "Noodle/Pasta-based dishes", "Chicken-based dishes" and similar.
  - Search hits:

    | Query | Hits | Examples |
    |---|---|---|
    | nasi lemak | 8 | fish set, chicken wing set, rice only, … |
    | chicken rice | 102 | |
    | laksa | 5 | Laksa, Penang laksa, … |
    | pho | 2 | Beef pho, Chicken pho |
    | ramen | 4 | Miso, Shio, Shoyu, Chashu |
    | dumpling | 19 | |
    | fried rice | ~40 | |
    | pad thai | 1 | |
    | dim sum | 12 | Har gao, chee cheong fun, … |
    | kebab/shawarma | 3 | Beef/Chicken/Mutton kebab wrap |
    | biryani | 4 | |
    | bibimbap | 1 | |
    | char kway teow | 1 | |

  - English names are native.
  - Example record: Laksa, crId F05060073, "yearOfData":2025, "sourceOfData":"Lab Analysis", "defaultPortion":"1 bowl(s) = 604g", with per-100 g values (energy 69 kcal, carbohydrate 6.94 g, sodium 511 mg, …) and per-portion values.
- **Download (partly verified).**
  - The UI has a CSV export of search and compare results (seen in the app JS).
  - **No official bulk dump or documented API was found (UNVERIFIED).** Settle by asking HPB through the SG FoodID / HPB feedback channel (hpb.gov.sg → Contact). Ask for a full CSV and confirm that the §10 licence covers a full copy in offline packs.
  - Do not bulk-crawl the backend API without HPB's agreement.
- **Nutrients: UNVERIFIED.**
  - Energy is kcal only.
  - Carbohydrate definition (total vs available) is unknown.
  - Many fields hold `-1`, meaning unknown.
  - Settle with HPB.
- **Update cadence.** The HPB page says "Last updated on 11 December 2026". Cadence is not stated.
- **Verdict.** Licence: server **yes**, offline packs **yes**, commercial **yes**, no ShareAlike. This is the **best dish coverage for US users' Asian food searches**. The blocker is getting the data in bulk, so ask HPB.

---

## 5. Other Asian sources

### Malaysia: MyFCD (MOH / IMR)
- **✅** https://myfcd.moh.gov.my/ shows only "scheduled maintenance until March 2027" and "© Kementerian Kesihatan Malaysia (KKM)".
- No licence was found. **UNVERIFIED / do not use.**
- Contact: MyFCD team, Nutrition Unit, Institute for Medical Research / MOH Nutrition Division.

### Thailand: Thai FCD (INMU Mahidol), and the ASEANFOODS regional tables
- **✅** https://inmu.mahidol.ac.th/thaifcd (Version 3, Aug 2025):
  - "© Copyright … Institute of Nutrition, Mahidol University (INMU) … All rights reserved."
  - "Non-commercial users are authorised to access and use the data free of charge, provided that proper acknowledgement is given to … INMU as the source and copyright holder. Reproduction for resale or other commercial purposes, including use in educational products or services, may incur fees. Applications for permission to reproduce, distribute, or otherwise utilise materials … should be addressed by e-mail to … kunchit.jud@mahidol.ac.th".
- Coverage: about 1,700 foods. Group T, "Mixed foods: ready-to-eat", has sub-groups Main dishes, One-plate dishes, Desserts, Snacks, Bakery. Names in English and Thai. Values per 100 g. Uses INFOODS tagnames including CHOAVLDF.
- **Verdict: no** without a licence. Non-commercial only, and redistribution needs permission.
- The ASEANFOODS regional tables are also run by INMU. Assume the same terms: **UNVERIFIED**, same contact.

### Philippines: FNRI PhilFCT
- **UNVERIFIED.** The host i.fnri.dost.gov.ph is unreachable from here.
- Search results show about 1,500–1,600 foods with free online access after login, and "© FNRI-DOST 2020". No licence was seen.
- Contact: philfct@fnri.dost.gov.ph.

### Vietnam: NIN Vietnamese FCT (2007; online 2017)
- **UNVERIFIED.** No licence page was found. Coverage is about 500 foods in the 2007 book.
- Contact: National Institute of Nutrition, Hanoi (viendinhduong.vn).

### Indonesia: TKPI 2017 (Kemenkes) / panganku.org
- **UNVERIFIED.** panganku.org sits behind a bot check. TKPI 2017 is mostly raw foods according to secondary sources.
- Contact: Direktorat Gizi, Kemenkes RI / panganku.org team.

### Hong Kong: CFS Nutrient Information Inquiry System
- **✅** https://cfs.gov.hk/english/nutrient/index.php: "The information provided is for personal non-commercial use and reference."
- The footer acknowledges that the data includes third-party data "which belong to" China CDC's Institute of Nutrition and Food Safety, USDA, FSANZ and INMU.
- **Verdict: no.**

### China: China CDC 中国食物成分表 (标准版, 6th ed.)
- Published as a commercial book: the 2nd edition was 北京大学医学出版社, 2009. No open licence or download was found.
- **UNVERIFIED; assume all rights reserved.**
- Contact: 中国疾控中心营养与健康所 (China CDC National Institute for Nutrition and Health).

### FAO/INFOODS regional tables
- Example: FAO/INFOODS West Africa 2019 is released under **CC BY-NC-SA 3.0 IGO** (per FAO publication front matter found in search), which is non-commercial and ShareAlike.
- Treat FAO tables as unsuitable if the app may go commercial.
- Licences for other FAO/INFOODS databases (uFiSh, BioFoodComp, uPulses) are **UNVERIFIED**. Contact: FAO licence request page.

---

## 6. Middle East

### Lebanon: Lebanese University traditional dishes (✅, best open option found)
- Paper: "Development of a Lebanese food exchange system based on frequently consumed Eastern Mediterranean traditional dishes and Arabic sweets", F1000Research 2021, doi 10.12688/f1000research.27461.1.
  - Article licence is CC BY 4.0.
  - Its data-availability section (Europe PMC full text, PMC7931253) names the files "Data-F1000Research-exchange list-traditional dishes.xlsx" and "Excel-Arabic sweets Exchange-F1000research.xlsx" and states: "Data are available under the terms of the Creative Commons Zero 'No rights reserved' data waiver (CC0 1.0 Public domain dedication)". Repository: OSF, https://doi.org/10.17605/OSF.IO/QKFN8
  - Coverage: 30 traditional dishes plus Arabic sweets, analysed for carbohydrate, fat, protein and fibre. The text mentions fattoush, shawarma, falafel and moujadara.
- Companion paper (sugar, salt and iron in Lebanese dishes): F1000Research 2020, doi 10.12688/f1000research.26278.1, CC BY.
- **Verdict.** Server, offline packs and commercial use all **yes** (CC0 data). The dataset is tiny and has macronutrients only. The OSF file contents were not opened (**UNVERIFIED** column set).

### Turkey: TürKomp (TAGEM)
- **UNVERIFIED.** turkomp.tarimorman.gov.tr reset or returned 503.
- Secondary sources describe free online access in TR/EN and a sustainability model of "Sectorial membership. Data set selling". That suggests reuse is restricted.
- Contact: TAGEM (Tarımsal Araştırmalar ve Politikalar Genel Müdürlüğü), Ministry of Agriculture and Forestry.

### Iran: NNFTRI Iranian FCT 2017
- **✅** The FAO listing (https://www.fao.org/food-composition/tables-and-databases/detail/(iran--2017)-iranian-food-composition-table/en) shows "Restricted access" and says the table is in EuroFIR FoodEXplorer.
- **Verdict: no.**

---

## 7. Nutrient definitions versus USDA FDC (for the importer)

| Source | Basis | Energy | Carbohydrate | Notes |
|---|---|---|---|---|
| USDA FDC (reference) | 100 g | kcal and kJ (Atwater) | by difference incl. fibre | |
| Taiwan TFDA | 100 g | kcal (熱量, 修正熱量); factors UNVERIFIED | 總碳水化合物 = by difference incl. fibre ✅ | Long format; one row per nutrient |
| Japan MEXT 8th ed. | 100 g edible portion | kJ and kcal ✅; based on available carbohydrate, amino-acid protein and TAG fat (not Atwater-general) | CHOCDF- (total by difference) plus CHOAVLM / CHOAVL / CHOAVLDF- ✅ | Map CHOCDF- to carbohydrate; store the energy method |
| Korea MFDS dish | 100 g **or 100 ml** ✅ | kcal | 탄수화물; definition UNVERIFIED | Normalise ml rows |
| Singapore SG FoodID | 100 g plus default portion ✅ | kcal | Definition UNVERIFIED | `-1` = unknown; store as NULL |
| Lebanon OSF | per serving / 100 g, UNVERIFIED | — | analysed | |

Per the project conventions, store missing values as NULL and keep provenance, including the energy method, on every row.

---

## 8. Ranked table

| Rank | Source | Licence (exact) | Server and search | Offline packs | Commercial | ShareAlike | Dishes (US-relevant examples) | English names | Format and cadence |
|---|---|---|---|---|---|---|---|---|---|
| 1 | **Taiwan TFDA 食品營養成分資料集** | 政府資料開放授權條款-第1版 (CC BY 4.0-compatible) ✅ | Yes ✅ | Yes ✅ | Yes ✅ | No | About 316 processed and prepared plus 116 pastries out of 2,213 (xiao long bao, dumplings, wonton, fried rice, congee, bao, siu mai, bubble tea) | Yes, 80% ✅ | CSV/JSON/XML ZIP, quarterly ✅ |
| 2 | **Singapore HPB SG FoodID** | SG FoodID Terms of Use §10 data licence ✅ | Yes ✅ (licence) | Yes ✅ (licence) | Yes ✅ | No | About 2,000 freshly prepared: laksa, nasi lemak, chicken rice, pho, ramen, pad thai, dim sum, kebab wrap, biryani, bibimbap ✅ | Native ✅ | Web plus CSV export; **bulk access UNVERIFIED** (ask HPB) |
| 3 | **Japan MEXT 八訂 増補2023** | "ご自由に利用して頂けます"; Q&A 1-11: no permission needed for books or apps ✅ | Yes ✅ | Yes ✅ | Yes, in practice ✅ | No | 55 prepared (gyoza, shumai, spring roll, fried rice, mapo tofu, curry, karaage, okonomiyaki, namul) of 2,538 ✅ | No (JP only) | Excel; irregular supplements, errata 2026-03 ✅ |
| 4 | **Korea MFDS 음식 표준데이터** | No KOGL badge ✅; Public Data Act bars restricting commercial use (FAQ ✅); MFDS policy: free use plus attribution ✅ | Likely yes | Likely yes; get written confirmation | Likely yes | No | Korean dish set from KNHANES recipes; count **UNVERIFIED** | No (KR only) ✅ | CSV/XLS/JSON/XML/API, "수시" / monthly ✅ |
| 5 | **Lebanon LU (OSF QKFN8)** | CC0 1.0 (data) ✅ | Yes | Yes | Yes | No | 30 dishes plus Arabic sweets (fattoush, shawarma, falafel, moujadara) | Yes | XLSX, one-off |
| — | Korea RDA 국가표준식품성분 DB | Agency policy: free use under Art. 24-2 plus attribution ✅; file licence UNVERIFIED | Unclear | Unclear | Unclear | — | Few dishes | No | Yearly |
| ✗ | Thai FCD / ASEANFOODS (INMU) | © INMU, non-commercial only ✅ | No | No | No (fees) | — | One-plate dishes | Yes | Web |
| ✗ | Hong Kong CFS NIIS | "personal non-commercial use" ✅ | No | No | No | — | — | Yes | Web |
| ✗ | Iran NNFTRI | Restricted access ✅ | No | No | No | — | — | — | — |
| ✗ | FAO/INFOODS regional | CC BY-NC-SA 3.0 IGO (West Africa ✅) | Non-commercial only | Non-commercial, SA | No | Yes | — | Yes | PDF/Excel |
| ? | Malaysia MyFCD | none found; site down until 2027-03 ✅ | UNVERIFIED | UNVERIFIED | UNVERIFIED | — | Malaysian dishes | Yes | — |
| ? | Philippines PhilFCT | UNVERIFIED (philfct@fnri.dost.gov.ph) | ? | ? | ? | — | — | Yes | Web, login |
| ? | Vietnam NIN FCT | UNVERIFIED (NIN Hanoi) | ? | ? | ? | — | Few | Partly | Book |
| ? | Indonesia TKPI | UNVERIFIED (Kemenkes Direktorat Gizi) | ? | ? | ? | — | Mostly raw | No | PDF / web |
| ? | China CDC 中国食物成分表 | Commercial book; UNVERIFIED (China CDC NINH) | Assume no | No | No | — | — | No | Book |
| ? | Turkey TürKomp | UNVERIFIED (TAGEM); "data set selling" model | Assume no | No | No | — | — | Yes | Web |

---

## 9. Suggested path

1. **Import Taiwan TFDA now.** Use the quarterly CSV ZIP; the weekly job can skip unchanged files.
   - Pivot the long format to wide.
   - Map 總碳水化合物 to carbohydrate (by difference); keep 熱量 as energy, with provenance noting the TFDA factors.
   - Use 樣品英文名稱 for EN search and fall back to Chinese.
   - Show the mandatory 顯名聲明 in the app's About/Sources screen and in each pack's metadata. Missing attribution voids the licence (Art. 3).
   - Fine for both server and offline packs.
2. **Import Japan MEXT.** Use the 2026-03-27 Excel files, with "日本食品標準成分表（八訂）増補2023年（文部科学省）" as the source label.
   - Map CHOCDF- to carbohydrate and keep MEXT energy with a method flag, since it is not Atwater-comparable.
   - Names are Japanese only, so EN/RU users need translated display names. The 55 group-18 dishes can be translated by hand.
   - Fine for both server and offline packs.
3. **Singapore SG FoodID: request bulk data before building.** The licence already allows commercial copying, redistribution and adaptation. This is the highest-value source for US searches like pho, ramen, laksa, nasi lemak, dim sum, pad thai and kebab.
   - Ask HPB (hpb.gov.sg Contact / SG FoodID feedback) for a full CSV or an approved API and refresh pattern. Have them confirm §10 covers offline packs.
   - Until then, do not crawl the backend.
   - Implement the §11 attribution notice with the access date.
4. **Korea MFDS dish file: download and stage server-side.** Download the CSV from data.go.kr in a browser, because this environment's connection was reset.
   - Normalise the 100 ml rows.
   - Ask the MFDS dataset contact (data.go.kr 문의) for a one-line confirmation that commercial reuse and redistribution are allowed. Cite Public Data Act Art. 3 and MFDS's own copyright policy. Without the KOGL badge this is the one residual risk.
   - Ship in offline packs after confirmation.
   - Names are Korean only and need EN/RU display names.
5. **Lebanon OSF CC0 set.** Optional, small. Good for a few Middle Eastern dishes such as shawarma, falafel and fattoush. Open the XLSX first to confirm the per-100 g columns.
6. **Skip** Thai FCD/ASEANFOODS, HK CFS, Iran, FAO NC-SA tables and China CDC. Revisit Malaysia (after March 2027), Philippines, Vietnam, Indonesia and TürKomp only if their owners publish an open licence. The contacts are listed above.
7. **Gap.** No openly licensed source found here covers Vietnamese, Thai, Middle Eastern or South Asian restaurant dishes at scale. Singapore covers many of them; otherwise, user recipes (the existing recipe feature) and USDA FNDDS "mixed dishes" remain the fallback.
