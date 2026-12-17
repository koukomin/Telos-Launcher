<!-- coderabbit-ai-generated:v1 -->

# Telos Fit and Samsung Health feature coverage

Samsung Health's published feature list is a comparison reference: [Samsung Health](https://www.samsung.com/us/apps/samsung-health/), [regional availability and device notes](https://www.samsung.com/uk/apps/samsung-health/), and [Samsung Health Monitor](https://www.samsung.com/us/support/owners/app/samsung-health-monitor/). Availability varies by country, software and hardware. [Android's Health Connect record list](https://developer.android.com/health-and-fitness/guides/health-connect/plan/data-types) describes what Fit can request; a compatible source must actually write the record.

| Area | Telos Fit today | Next work and dependencies |
| --- | --- | --- |
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6e64f5008e74394e60b530cc1456cfa5ba0220a962991037e20fa9f17e4135a4 -->

| Daily activity | Custom Today cards, step goals, GPS walk/run/ride sessions with laps and private routes, workout history, saved strength routines and progress | Expand sport templates, accessibility testing, maps and optional direct watch capture. |

<!-- /coderabbit-ai-generated:v1 -->
| Food and hydration | Catalogs, barcode and label scans, nutrients and coverage, custom foods, recipe servings, meal plans, water goals and optional water sharing | Add editable Today tiles, hydration reminders and target history. |
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7bb983606931b4d302228d455161e2fa403d6238b698bd029b93bc2d6f0346f1 -->

| Sleep and recovery | Priority-aware duration, sleep stages, a bedtime reminder and guided breathing | Add longer stage history and optional coaching based on transparent rules. Samsung’s branded Sleep Coaching and Energy Score are separate. |

<!-- /coderabbit-ai-generated:v1 -->
| Body and vitals | Weight, height, BMI, heart rate, body fat from a connected source, and local biometric logs | Add charts and supported read-only imports for more Health Connect records. Fitbit, Samsung, and other sources can differ in what they export. Galaxy sensors such as impedance and antioxidant measurement require compatible hardware and supported access. |
| Medication and cycle | Local medication reminders and history, supplement logging, medication record read access where supported, and local period logging | Expand reminder routines and cycle history. Drug interactions and medically meaningful predictions require a maintained validated data source and separate product work. |
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:442ac54149f1c48dd197b3a03746103d96a12167e1070494592e46abc0fe25c7 -->

| Mindfulness and training content | Offline guided breathing and a strength coach with push-up/pull-up progression and form diagrams | Add more original plans or licensed training content. |

<!-- /coderabbit-ai-generated:v1 -->
| Together and connected devices | Health Connect links, portable local backup, and source information | A social challenge system needs accounts, consent, syncing and abuse controls. Direct Galaxy Watch/Ring features, Samsung's clinical tools, and regional features require their respective device and provider support. |

Sensible delivery order: finish device validation of Today and Exercise, add live exercise and routes, then expand sleep, trends and mindfulness. Plan watch, social and clinical integrations separately around verified data access and device support.
