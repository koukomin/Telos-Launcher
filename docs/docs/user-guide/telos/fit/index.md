# Fit

Fit shows today’s activity. **Sources** is the hub:

- **Health Connect** is how Telos reads steps, heart rate, sleep, weight, calories and distance.
- **Google Fit / Google Health**, **Garmin Connect**, **Samsung Health** and **Huawei Health** are opened from Fit when they are installed. Turn on Health Connect (or the Health Connect bridge) inside those apps, then tap **Connect** on Health Connect in Fit.

Telos does not log into Garmin, Samsung or Huawei cloud accounts. Those apps already push into Health Connect on current Android. Huawei phones without Health Connect stay on local Fit data until HMS Health Kit is added.

Grant Health Connect permissions the first time. Fit does not upload your health data. The Health Connect privacy/rationale screen for Telos is Fit’s rationale activity (one per APK).

Steps, heart rate, sleep, weight, calories and distance start empty until Health Connect provides them. Nutrition and water start empty until you log them. Fit does not show sample meals or sample step counts.

## Food diary

**Nutrition** is a local diary. It searches [Open Food Facts](https://world.openfoodfacts.org) and [USDA FoodData Central](https://fdc.nal.usda.gov/) (FoodYou-style multi-database search, reimplemented) in the phone language for foods and dietary supplements, including barcodes from Telos Camera. Logged foods are saved in a local library for faster re-entry. You can:

- Log breakfast, lunch, dinner and snacks with serving grams, calories, protein, carbs, fat, fiber, sugars and salt
- Search and log supplements (vitamins, omega-3, protein powder, creatine, and catalog matches)
- Log walks, runs, cycling, weights, yoga or swimming and see remaining calories (goal − food + exercise)
- Set calorie and macro goals, save today as a recipe, and keep the diary on the phone

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ab496b795484c16ed810c7f279914f6556513f7e99eb2071902c91b26c0aac72 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:71371a3424b2fbc1f6eb50ec6c55ec0b062fcb960c68871b3daf7d7d8be5dc7c -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a17de186dfbe5f994c9409fcc2c6fa1adea12ad716d286a1d98c1fe1152c0957 -->

Food, supplements, exercise and applied recipes are saved to the selected diary date. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e8fa8b1fba16d55564b8b84c9825707d6ba24894366513d0f039a4b62dab1d0d -->

Nutrition actions wrap to fit the screen, and the catalog, goals, biometrics, exercise and quick-entry dialogs scroll when needed.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

The home-screen **Fit** widget shows today’s steps, a calorie sparkline, remaining calories, and one-tap water (+250 ml) and snack logging.

<!-- /coderabbit-ai-generated:v1 -->

A rolling **TDEE** estimate uses the last week of intake plus scale change (about 7700 kcal per kg). <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:990558aeedc3dbc8d3bcc726786d29d43097a8a51d123ca3455ad1de4359f878 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3f6fdf64650081df675621208b44c995266682c70919c785b62d661145a83ce7 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1aecc085a1d30d592af7f84b4e14ac01969de4efa745562047af98d5727bd0de -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:60154dacd5983dc359a785e45e97d669918122a85bdd149062e5c2aa53bba258 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5117dbc44c795c9f2558a12c258e010da16ded91e7db08f4c35e7298677e105f -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d698d3396994aaa07e60c21ce914cc9f15bce922aabf556be1cf89c9b9d9c225 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ebfb557cec0af7fefc546149408546ab9d7d174b745c52850bebd89adb4b6246 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7cc10ee0d7434f3b964e80ed7150472477d32e4f487abc3e649755fe7c1c7f99 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:38c4647dca504249feb51d292e212b047eaceaf883d9b21b50e9ba8dc37a2af3 -->

Text searches can show USDA results when Open Food Facts is unavailable, and vice versa. Barcode lookup uses Open Food Facts.

<!-- /coderabbit-ai-generated:v1 --> USDA food searches skip invalid nutrient values and use another valid value when available.

<!-- /coderabbit-ai-generated:v1 --> The water tracker shows the goal saved in Nutrition settings. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:49a3166afc862307cdaed9007c92edff3cd8be4e4085dcf12fbc89c28bfd8571 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bd60b24ae673021455a9421978e7465890c77fcfde1ba07f4eb9a75102d3d7f2 -->

Water and food logged in Fit and its widget update the same diary and daily totals. The widget refreshes its goals, food graph and expenditure estimate when the corresponding saved data changes.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 --> Water and food views advance with the date; a selected past day remains open. Health Connect daily totals start at local midnight, including daylight-saving changes. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:32db67e0a8eb9df8ee21ad03d00779a171e163309233a1040efb4d52bd427a90 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9786d8ea41434f0fe83eca817dde2833a368161820b796b1a4af82c778053269 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a7485b34787260ce6484e76e25720bc691fc4ddce44725f2cc647a0495b83069 -->

The device step counter starts a new daily count from its first available sample; connected Health Connect data can supply earlier recorded steps, and later sensor steps continue from that total. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bfc10dcee49b83f1d699f63a60f601149cd24fd4e7aca5e5363d7df7c9a56cf9 -->

Fit and its widget preserve the device-only count across launcher restarts separately from Health Connect totals. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c032314b8af316da3d95829a831e18ddc3166610ddbab6bbec2eb4051a22081e -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e4cc0ae7e2bff2cc5a0828624048f88979f985997e741a95e58a80d158abc778 -->

Shared sensor samples are counted once, including delayed samples. The widget can track steps using a device step counter or step detector.

<!-- /coderabbit-ai-generated:v1 --> A diary restored on another installation starts a fresh sensor baseline. Device-only steps are recorded while Fit or its widget is tracking.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

**Suggest from profile** uses the public Mifflin–St Jeor formula when weight and height are available. Missing measurements are never replaced with sample readings.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 --> Quick-add logs kcal without search, you can switch kJ, export CSV, pick past days, see a logging streak, undo the last water sip, and fasting starts with an eating-disorder warning. **Daily Dozen** is a serving checklist (beans, greens, grains, and the rest of Dr. Greger’s public list). It is not the NutritionFacts.org app.

**Describe meal** looks the text up in Open Food Facts/USDA. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:dcd40404b1fff0f6f315c49b7dff572f544c91e6ced25a79c371356789530ad9 -->

Recents and starred favorites re-log in one tap. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bd0b5e42cf76c36533ff4c31e882cb1030e6d7516d704f636225aac0b753a32a -->

An entry that is both a favorite and recent appears once in the shortcut list. Favorite changes refresh the list while Nutrition is open.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 --> Search shows remaining calories if you add that item (what-if). Fud AI photo/voice BYOK coach, Bluetooth scales, and the 877-exercise library are not in Telos.

Micronutrient bars compare today’s foods and supplements to public adult RDAs (vitamins A–K, B vitamins, calcium, iron, magnesium, potassium, zinc, phosphorus, sodium, cholesterol). <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:377370e335ba3270d4984184c443fb60c20a361db6fd9f2fc34c64cc3c31572f -->

You can start a fasting timer, log glucose / blood pressure / ketones, copy yesterday’s diary, and see the last seven calorie days. Fit checks measurement input before saving and distinguishes newly entered zero values from empty fields. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f6b8a71f1bc6a8cfbf5c2454e54cf1a8d7309696fadc76178a5561959868995c -->

Existing legacy zeroes remain interpreted as missing; older Telos versions may not display newly saved zeroes and can erase them when saving biometric entries.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 --> Telos does not use Cronometer’s cloud, AI photo logging, or Pro clinic tools. Data stays on the phone. Open Food Facts only fills nutrients the product actually lists.
