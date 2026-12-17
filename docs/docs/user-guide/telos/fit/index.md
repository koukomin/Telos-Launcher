# Fit

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0ef169950cbb153fe8d6154408a186d6d92605dc9c20021af8557aedfc137e74 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:8ad0215583b6bb3492924cd2dd81f95bbbc6919c69b310ebfb48c67318eec1d1 -->

**Today** shows steps, activity, food, water, sleep and body measurements in cards. Use the bottom bar to move between **Today**, **Exercise**, **Nutrition** and **Trends**. Open **Sources** from the link button in the top bar or the Sources card on Today.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:66c44f6f6fd3de123a67dbf885bb9a0fb38936b55b829277a69f419e12f913f6 -->

Use **Customize Today** to move a card up or down, pin it to the top, or hide it. The layout is saved on this device. **Weekly review** compares the last seven days with the preceding seven for steps, calories, sleep and training. Averages count reported days only. The calorie comparison omits days where an entry lacks calories. For training, choose Telos Fit or Health Connect to see their separate totals; the same workout may be present in both. Health Connect uses your app priorities for overlapping Activity data. If the read fails, retry in the review. Tap a date to inspect its value and entries.

<!-- /coderabbit-ai-generated:v1 -->

**Bedtime** lets you pick a time, enable an optional Android reminder, or start a guided breathing session. The reminder may be delayed by Android. The breathing timer runs offline and displays when to breathe in and out.

<!-- /coderabbit-ai-generated:v1 -->

Use **Exercise → Goals** to change your step goal. Exercise also opens workout routines, logs a manual session, and shows your local workout history by week. The active-time total from Health Connect is displayed separately, since workouts logged in Fit may already be in that total. The water card uses the goal set in Nutrition. In the food card, calorie coverage explains partial totals.

When a connected source reports measured body fat, Today displays the latest reading within the past 30 days, with its measurement date. If Android reports sleep stages for a single contributing source, open **Details** on the Sleep card. Stage durations use the same overnight window as Fit's total. Unknown stages stay unknown, and the total follows Android's source priorities.

**Sources** is the hub:

<!-- /coderabbit-ai-generated:v1 -->

- **Health Connect** is how Telos reads steps, heart rate, sleep, weight, calories and distance.
- **Google Fit / Google Health**, **Garmin Connect**, **Samsung Health** and **Huawei Health** are opened from Fit when they are installed. Turn on Health Connect (or the Health Connect bridge) inside those apps, then tap **Connect** on Health Connect in Fit.

Telos does not log into Garmin, Samsung or Huawei cloud accounts. Those apps already push into Health Connect on current Android. Huawei phones without Health Connect stay on local Fit data until HMS Health Kit is added.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ae58b7b90966a99396659a5171b8d1d7e7a45d58668c899eae44dbaf0be8ff78 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1004afbe2a1354d48341a29112e9aed3839ab6f85f879dffa2c621f58bb5b7a8 -->

Fit checks Health Connect every time you open or return to it. **Sources** shows whether Android needs an install or update, lets you refresh the connection, and uses any permissions you grant. Height, hydration, and exercise duration appear there when Health Connect supplies them. Hydration in Sources is separate from the water you manually log in Fit. Each available metric shows which apps contributed data and when Fit last read it. A last-read time tells you when Fit got the data; it is not the time when your device measured it. Sleep uses the Health Connect sleep aggregate for the previous local noon through today's noon (or the current time if it is earlier), so a session that began before midnight can be included. Health Connect applies your app priorities for overlapping sleep records.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5b981dc69b51df2046a415b5ae5d8a5f77c7e059865043f25ab8e05254c515f5 -->

Grant Health Connect permissions for the data you want Fit to display. Fit does not upload Health Connect records. Only the food, brand, or barcode you type or scan goes to the food databases.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:122cc8b88a59c63b728ed0fd03a65d0ee10b292c6fdd0f01ecb1c6632c620b1f -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:245a7c44993a41c2156be89959617a251df0582d6dc0b46e9b10ce7c0702cc18 -->

The local diary can open while Health Connect is still checking permissions or waiting for a slow provider. **Share with Health Connect** in Sources is off by default. After enabling it and granting write access, Fit can share future water and workout changes. Each day's water is shared as one cumulative record, and each workout keeps its own stable ID when edited. The home widget shares water through the same path when sharing is enabled. Sources shows how many changes are waiting, the last successful send, and an explanation if Health Connect is unavailable, takes too long, or lacks permission. Pending changes retry when Fit is reopened or refreshed. Android can also retry them in the background while sharing is enabled; battery restrictions or missing permission can delay a retry. You can also tap **Retry** to send them again. Disabling sharing clears pending work. To delete previously shared records, manage them in Health Connect.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

Steps, heart rate, sleep, weight, calories and distance start empty until Health Connect provides them. Nutrition and water start empty until you log them. Fit does not show sample meals or sample step counts.

## Food diary

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4030780f506f77b7a8d59dc5b8e042e8410e3220db6ee066fceb5c12c37bc341 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a5a54000fbb4b207cce53a5112a1980b9346fc1c1a96247677d773b13e85c437 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9a4c88b9d14f45511f3328b24d6cfc2be6444c641ad5f4067f7d649ba3e4f9e0 -->

**Nutrition** is a local diary. Saved food matches appear as you type, and [Open Food Facts](https://world.openfoodfacts.org) and [USDA FoodData Central](https://fdc.nal.usda.gov/) results appear independently. You can also scan a barcode with Telos Camera. Choose the correct product, enter the serving in grams, and review the source and nutrition before logging it. A catalog can temporarily limit requests; saved foods and manual logging remain available. Recent catalog matches are also kept in a bounded local cache for offline search. Cached results show their source and the time Fit last checked the catalog, when known. Choose **Refresh** on a cached result to search for current values and review the returned matches. Past diary entries keep their saved values. Exact names and Greek accent-insensitive matches appear first.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:45fa509e4b6a6fd77179185b70ac2e3074e0c071a81cfcd69add527cea0d3af2 -->

Use **Add Food** or **Scan barcode** at the top of Nutrition. The barcode action opens Telos Camera and returns the match to the selected diary day. Recent foods and favorites are below the daily summary. Diary entries are grouped by breakfast, lunch, dinner, snacks and supplements.

Tap an entry for its nutrition and choose **Edit portion** to correct it. Decimal grams work with a comma or a decimal point. A household unit appears only if the food catalog gives an explicit conversion to grams. **Undo** can reverse a recent addition, deletion or portion change.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3e76e8be0b9f3c58b7e40c0f42384a71523ce02d4cd236bac5f87da02a5130a0 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:acc793c51e687e5d91ad81c7ce6d898f3fdc376edf03a30820aff0d55b7e6b16 -->

Open **Details** to see the day's totals and the number of food entries that reported each nutrient. A reported zero is displayed as zero. Entries with incomplete labels can give partial daily totals. The daily summary identifies incomplete calorie coverage and hides the remaining-calorie estimate until all entries report calories. An explicitly reported zero remains a value.

<!-- /coderabbit-ai-generated:v1 -->

### My Foods

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:dfa53216a0426be2c4b641fec9892ce6e05609d69e40edaad6a514073fd3ef00 -->

Open **My Foods** in Nutrition to create a personal label. Enter the values per 100 g, a default portion, and an optional barcode. You can also start a correction from a catalog result. A saved barcode match is available without an internet connection. Corrections apply to future logs; saved diary entries keep the nutrition they originally recorded.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0e8f629600370e183a9e3d7d07989033fdad97c059ec41c3285ff5a6b00646dc -->

Choose **Scan nutrition label** to take a photo or pick one. Fit reads the photo on your phone. Check the recognized values and choose the column and quantity printed on the label: per 100 g, per 100 mL, or per serving. For volume or serving labels, supply the gram weight of that amount before importing. Check the filled fields and correct them before saving. A label may have values the scan does not recognize. Fit also looks for common vitamins and minerals, keeping each nutrient in its displayed unit. Unrecognized fields are shown as missing and can be entered manually. Review every recognized value against the package.

<!-- /coderabbit-ai-generated:v1 -->

### Meal planner

In **Nutrition → Meal planner**, create a meal template from foods in your diary or choose foods from the catalog. Choose a day and meal category, then add the template. Planned portions stay out of your totals until you tap **Mark as eaten** on that day or later. Undo removes the new diary entries and makes the plan available again. Editing a template leaves previously planned and logged portions as they were.

### Workouts

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:92c57e2594b219c53908d926a69adf51d444b264cd0c9db08b67620016229de3 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:781101d30665595252d76c2e152cc0de28d53478ad12fb7609ea63a570ecb9ea -->

Open **Exercise → Workouts** to build a routine with the movements, sets, target reps and weights you want. Start a routine, adjust the weight and reps for each set, and mark each finished set. The rest timer starts when you complete a set and you can choose its length or stop it. Fit shows sets from your last session with that movement. Saving adds one workout to the diary and puts the completed sets in **History**. Your active workout is saved on the device as you change it. Close the session to pause it; use **Continue** to resume, or delete the draft. The optional rest notification requires Android notification permission and may be delayed by Android.

In **Exercise → GPS workout**, choose a walk, run or ride and grant precise location. Fit tracks active time, distance, average pace and manual laps. Pause excludes that time and location gap. Recording can continue while the screen is off and the notification is active. Save when finished; open the workout's details for a private route sketch and lap splits. Delete the route to remove its coordinates while retaining the workout and splits. Coordinates stay in a separate local store outside Android backup, Fit exports, and Health Connect.

In **Exercise → Strength coach**, choose a push-up or pull-up variation and enter the number of clean reps you can do in one set. Choose 100 reps across several sets or 100 in one set. Fit suggests a practice session and tracks the chosen goal using your records for that variation. Start the session and record the actual reps in the workout log. Use **Trends** under Exercise to review reps, added weight, training volume and personal bests, or compare two sessions of one routine.

[Read the 100-rep training guide](strength-coach.md) for examples, form cues and the research behind the coach.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

### Trends

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:31beae7e212cc845046f09cd37291884d46af68f80e2177434d6ccd58bacfafc -->

Choose **Trends** and a 7-, 30- or 90-day window for energy, protein, weight, steps or sleep. The chart leaves gaps where no value was recorded. Energy and protein averages use days where every food entry reports that nutrient; the details list shows partial amounts and how many entries reported them. A reported zero remains a value. Other averages use days with data. Weight can be entered locally. Steps, weight and sleep can also use data from Health Connect. The older part of a Health Connect chart may be empty until you grant the optional history permission on supported devices.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

You can also:

<!-- /coderabbit-ai-generated:v1 -->

- Log breakfast, lunch, dinner and snacks with serving grams, calories, protein, carbs, fat, fiber, sugars and salt
- Search and log supplements (vitamins, omega-3, protein powder, creatine, and catalog matches)
- Log walks, runs, cycling, weights, yoga or swimming and see remaining calories (goal − food + exercise)
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a9c498f06450df17bfc1d7764fe8f8658acb32446d226685d9e739c5f13840fd -->

- Set calorie and macro goals, build recipes, and keep the diary on the phone

<!-- /coderabbit-ai-generated:v1 -->

The home-screen **Fit** widget shows today’s steps, a calorie sparkline, remaining calories, and one-tap water (+250 ml) and snack logging.

A rolling **TDEE** estimate uses the last week of intake plus scale change (about 7700 kcal per kg). <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:990558aeedc3dbc8d3bcc726786d29d43097a8a51d123ca3455ad1de4359f878 -->

**Suggest from profile** uses the public Mifflin–St Jeor formula when weight and height are available. Missing measurements are never replaced with sample readings.

<!-- /coderabbit-ai-generated:v1 --> Quick-add logs kcal without search, you can switch kJ, export CSV, pick past days, see a logging streak, undo the last water sip, and fasting starts with an eating-disorder warning. **Daily Dozen** is a serving checklist (beans, greens, grains, and the rest of Dr. Greger’s public list). It is not the NutritionFacts.org app.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a2d3a14f79602e4cfea8a8e82ef4c4c0649e3869b3e0799d26a461845465058c -->

**Describe meal** opens the same match and serving review. Recents and starred favorites re-log in one tap. When the catalog reports energy, the serving preview shows how many calories would remain after adding it.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4ed75bd31d105142686310e3f900419e15d9d070a83253586da716a72242b806 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f3c54e08b7b9585e9019c5fdca4356a62b28500bf5e323320adc8b19b327e6b1 -->

Micronutrient bars compare reported daily amounts with general adult reference values. You can start a fasting timer, log glucose, blood pressure and ketones, copy yesterday’s diary, and see the last seven days with calorie entries.

### Recipes

Choose **Create recipe**, add ingredients from the catalog, and enter the total cooked weight and number of servings. When you log part of the batch, Fit calculates nutrition from that fraction and uses the cooked yield for the serving weight. You can edit a recipe without changing any portions already logged. Older saved recipes still let you add their original ingredients; edit one to set a cooked yield and start logging servings.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f52514679ea233144732ed5bca323b007db7c45aef437058fe06fdae02b9eb24 -->

Fit imports existing meals, exercises, recipes and favorite foods into the local journal on first use. An interrupted import can be retried without duplicating entries.

### Backup and restore

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b3caadf677358ccd6cf197b59b9c1a7cb66e7e98a1a7d93a45c42d3dd8792458 -->

From Nutrition, open **Backup and restore** to save a versioned JSON file. The backup includes meals, workouts and their sets, logged water, recipes, meal templates and plans, training routines, saved foods and goals. Turn on encryption to protect the backup with a password. You need the same password to restore that file on another device. Standard JSON backups remain supported. Medication history is a separate opt-in for either format.

Restore previews new entries and duplicates, and keeps records already on the device when there is a conflict. You can choose whether to restore goals or medication history before applying. Restoring a file doesn't enable reminders or share restored entries with Health Connect.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Medications and supplements

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:039659253b22345e63a249796e762c5b40de21654fb9f4b2c195f9a4fa38797f -->

Open **Medications & Supplements** on the Dashboard. Add a medication with its name, dose and time as shown on your own instructions. Mark the current day as taken or skipped and review earlier days in **Medication history**. You can correct the current day, edit the medication, or delete it. Historical entries stay in the local history.

When editing a medication, choose a reminder time and allow notifications. Reminders are daily and Android may delay them. The notification contains no medication name or dose. Disable the reminder independently of the checklist. **Log supplement** opens the nutrition catalog and includes reported nutrients in the food diary.

<!-- /coderabbit-ai-generated:v1 -->

If Android exposes the Health Connect medical records feature, the panel offers a separate permission for medication records. Any records supplied by a connected app appear read-only. They do not mark a local checklist item as taken. Fit automatically checks for the feature again when you return after an Android or Health Connect update.

<!-- /coderabbit-ai-generated:v1 -->
