# Smart coaching: goal date, safe limits, further features

Researched 2026-12-26. Terms follow `GLOSSARY.md`. **[I]** marks my inference or calculation. "(abstract)" means only the abstract was read. Sources I could not open are listed at the end.

## Recommendations

1. **Goal weight and date: use Hall's linearised model.** It needs two constants per person and one exponential, and runs on the phone. Do not divide the kilograms by the weeks and multiply by 7700: that plan falls well short.
2. **Re-solve from the Weight Trend, still as a Target Adjustment the user accepts.** Stop chasing the date in the last four weeks.
3. **If the date is too soon, offer the earliest date that fits the limits.** Never go under the floor or over the pace limit to meet a date.
4. **Add checks:** goal weight at BMI 18.5 or more, a question about pregnancy, breastfeeding and eating disorders, and a lower pace limit for gaining.
5. **Build next, in this order:** incomplete Days, expected date as a range, maintenance phase after the goal, protein Target while losing. Then plateau detection and Food suggestions.

## 1. Calories from a goal weight and date

### How wrong is the static rule?

The 7700 rule fails mainly because it treats the starting deficit as constant. Energy use falls as weight falls, so the deficit shrinks. The number itself is reasonable for modest changes in people with overweight ([Hall & Chow 2013](https://pmc.ncbi.nlm.nih.gov/articles/PMC3859816/)).

- **Measured:** in seven closely controlled studies (103 adults, about 65 days) people lost 20.1 lb; the rule predicted 27.6 lb. In the five studies a dynamic model could simulate, it predicted 18.4 lb against 17.0 lb observed ([Thomas 2013](https://pmc.ncbi.nlm.nih.gov/articles/PMC4024447/)).
- **Modelled:** for a 100 kg sedentary man eating 480 kcal/day less, the rule gives 22 kg in year one, about 100 % more than the dynamic model. The real curve flattens near 75 kg ([Hall 2011](https://pmc.ncbi.nlm.nih.gov/articles/PMC3880593/)).

My simulation **[I]** of Hall's equations 3-8, without the early water and glycogen terms, for 500 kcal/day less and no later adjustment:

| Case (age 40) | Method | 3 months | 6 months | 12 months |
|---|---|---|---|---|
| Man, 90 kg, 180 cm, activity 1.6 | 7700 rule | 5.9 kg | 11.8 kg | 23.7 kg |
| | Hall, full | 4.4 | 7.9 | 12.9 |
| | Hall, linear | 4.3 | 7.7 | 12.6 |
| Woman, 75 kg, 165 cm, activity 1.6 | Hall, full | 4.3 | 7.8 | 12.9 |
| Woman, 95 kg, 165 cm, activity 1.4 | Hall, full | 4.1 | 7.7 | 13.6 |

So the rule overstates loss by roughly 35-45 % at 3 months, 50 % at 6 and 75-85 % at 12. The linear version stays within 0.3 kg of the full one over a year.

The NIDDK Body Weight Planner uses the full Hall model and also plans for a goal weight within a set time ([NIDDK](https://www.niddk.nih.gov/health-information/weight-management/body-weight-planner)). Thomas et al. offer spreadsheets and Java tools; their paper does not print the model's equations.

### Equations

Source: [Hall 2011 web appendix](https://www.niddk.nih.gov/-/media/Files/BWP/Hall_Lancet_Web_Appendix.pdf), equations 4, 8 and 10-15. Energy is converted here to kcal (÷ 4.184).

```
Starting fat mass, kg (H in metres, W0 in kg)
  men:   F0 = W0/100 * (0.14*age + 37.31*ln(W0/H^2) - 103.94)
  women: F0 = W0/100 * (0.14*age + 39.96*ln(W0/H^2) - 102.01)

a     = 10.4 / F0                                (lean change per kg fat change)
delta = ((1 - 0.1)*activity - 1) * resting / W0  (resting = Mifflin-St Jeor)
beta  = 0.24                                     (0.10 food processing + 0.14 adaptation)

rho = (179 + 9441 + a*(229 + 1816)) / ((1 - beta)*(1 + a))    kcal/kg
eps = ((3.11 + 21.99*a)/(1 + a) + delta) / (1 - beta)         kcal/day per kg
tau = rho / eps                                               days

Model:  rho * dW/dt = (intake - M0) - eps*(W - W0)
```

`M0` is maintenance at `W0`. Solved for a constant intake **[I]**, with `D` = kg still to lose (negative for gain), `T` = days left and `M` = maintenance at the present weight:

```
Target                = M - eps * D / (1 - exp(-T/tau))
Maintenance at goal   = M - eps * D
Weight after t days   = W + (intake - M)/eps * (1 - exp(-t/tau))
Pace at the start     = (M - Target) / rho                    kg/day (the fastest point)
Observed maintenance  = mean intake - rho * slope             slope in kg/day
```

Fixed averages also exist: rho 9100, eps 22 ([Hall & Chow 2011](https://pmc.ncbi.nlm.nih.gov/articles/PMC3127505/), seen only as a search extract). Prefer the personal values, since the app already has every input: a lean 70 kg man gets rho of about 7,700, a 95 kg woman about 10,700 **[I]**. The fat formula breaks down at low BMI, so clamp `F0` to a sensible minimum.

Check **[I]**: for a 100 kg man (180 cm, 40 years, activity 1.5) the formulas give 24.7 kg eventual loss at 480 kcal/day less and a half-time of 359 days. The paper says about 25 kg and about 1 year.

### Worked example [I]

Man, 40, 180 cm, 90 kg, activity 1.6, wants 80 kg in 26 weeks (182 days). Maintenance 2,928 kcal; rho 9,566; eps 23.6; tau 406 days.

| | Current method (0.385 kg/week × 7700 / 7) | Linear model |
|---|---|---|
| Daily deficit | 423 kcal | 652 kcal |
| Target | 2,505 kcal | 2,276 kcal |
| Loss after 26 weeks if the Target never changes | about 6.6 kg | 10 kg |
| Maintenance at 80 kg | not calculated | 2,692 kcal |

Today's Target Adjustments would close part of that gap, but late and in steps of at most 150 kcal.

### Keeping it up to date [I]

- **Use one rho everywhere.** `observedMaintenance` uses 7700. In today's code the same 7700 is used to set the deficit, so the error cancels when the person is on pace. With the new formula it no longer cancels: at 0.5 kg/week, 7700 gives a maintenance about 100 kcal lower than 9100. The same bias would set the Target too low once the goal is reached.
- **Re-solve about every two weeks**, with the remaining kilograms and days.
- **Freeze in the last 28 days.** With four weeks left, half a kilogram of error in the weight moves the Target by about 175 kcal.
- **The Weight Trend lags** by about 9 days, or 0.6 kg at 0.5 kg/week. Use the end of the 28-day regression line for `D`.
- **The minimum data rule is weak.** Assuming 0.5 kg of random daily scatter, 28 daily weigh-ins give a 95 % range of about ±180 kcal. Six weigh-ins over 14 days give about ±650 kcal. The original authors ask for daily weights over more than 28 days for a range under 300 kcal ([abstract](https://pubmed.ncbi.nlm.nih.gov/?term=10.3945%2Fajcn.111.014399)). Raise the minimum, or blend with the formula estimate.
- **Consistent under-logging is mostly harmless here:** observed maintenance is then in "logged" calories too. Changing logging habits is not harmless.
- **Ignore the first 2-3 weeks** of a new Goal. Glycogen and water move the scale and the linear model leaves them out.

Validation over two years in 140 people, using model and body weights: group averages within 40 kcal/day of the reference method, but a typical individual error of 215 kcal/day ([Sanghvi 2015, abstract](https://pubmed.ncbi.nlm.nih.gov/26040640/)). Show ranges, not false precision.

## 2. Safe limits

| Topic | What the source says | In the app |
|---|---|---|
| Rate of loss | CDC: gradual, about 1-2 lb (0.5-0.9 kg) a week ([CDC](https://www.cdc.gov/healthy-weight-growth/losing-weight/index.html)). AHA/ACC/TOS: first goal 5-10 % within 6 months ([2013](https://pmc.ncbi.nlm.nih.gov/articles/PMC5819889/)) | 0.75 %/week is reasonable; also cap at 0.9 kg/week **[I]** |
| Deficit | AHA/ACC/TOS: 500 or 750 kcal/day, or 30 %. NICE names no figure; many trials used 500-800 ([NG246](https://www.nice.org.uk/guidance/ng246)) | Warn above 750 **[I]** |
| Minimum energy | AHA/ACC/TOS: women 1200-1500, men 1500-1800; under 800 only with medical care. NICE: 800-1200 only within specialist services, for at most 12 weeks | Floors fit. 1200 is the very edge of NICE's restricted range |
| Goal weight | NICE: healthy BMI is 18.5-24.9 | Refuse a goal under 18.5. The code checks only the present BMI |
| Rate of gain | No guideline figure found. In athletes, extra energy brought more fat but no more lean mass ([Garthe 2013, abstract](https://pubmed.ncbi.nlm.nih.gov/23679146/)); faster gain predicted thicker skinfolds in a trial of 17 completers ([Helms 2023, abstract](https://pubmed.ncbi.nlm.nih.gov/37914977/)) | Limit gain to 0.25-0.5 %/week **[I]** |
| Who should not use it | NIDDK: under 18, pregnant or breastfeeding. NICE: consider an eating disorder assessment before restrictive diets | Ask once; if yes, keep the diary and switch coaching off **[I]** |

Is slower better? A trial aiming for 15 % loss in 12 or 36 weeks found the same regain, about 71 % ([Purcell 2014, abstract](https://pubmed.ncbi.nlm.nih.gov/25459211/)). In athletes, 0.7 % a week kept more lean mass than a planned 1.4 % ([Garthe 2011, abstract](https://pubmed.ncbi.nlm.nih.gov/21558571/)). The pace limit protects muscle and food quality; it does not prevent regain.

### When the date is unrealistic [I]

Calculate the earliest date that meets both limits. `r` is the largest pace in kg/day.

```
T_pace  = -tau * ln(1 - D / (tau * r))
T_floor = -tau * ln(1 - eps * D / (M - floor))
earliest = max(T_pace, T_floor)
```

If a logarithm's argument is zero or less, no date works at a constant Target within that limit. For the example above, the earliest is about 120 days. Then offer three choices: the earliest date, the weight reachable by the chosen date, or a first step of 5 %. Do not add exercise to make it fit.

## 3. Other features

| Feature | Evidence | Data | Risk | Effort |
|---|---|---|---|---|
| **Incomplete Days** | Under-reporting is common: 15 % in a single 24-hour recall ([Freedman 2014, abstract](https://pubmed.ncbi.nlm.nih.gov/24918187/)). None for a detection rule | Entries | Low if the app asks "Was this everything?" and never fills gaps. The present half-of-median rule misses a skipped dinner | Small |
| **Expected date as a range** | Model above. A 5 % error in starting energy needs alone gives ±4 kg after several years (Hall 2011) | 28 days of weights, intake | False precision. Say "March to May"; hide if the range is too wide | Small |
| **Maintenance phase after the goal** | A programme built on daily weighing, face to face: 46 % regained 2.3 kg or more, against 72 % of controls. The internet version's average gain matched the controls' ([Wing 2006, abstract](https://pubmed.ncbi.nlm.nih.gov/17035649/)) | Goal weight, Trend | Low. Use a band of about ±2 kg, not one number **[I]** | Small |
| **Protein Target while losing** | Higher protein spared 0.43 kg of lean mass on average over about 12 weeks ([Wycherley 2012, abstract](https://pubmed.ncbi.nlm.nih.gov/23097268/)): real but small. The app now uses 0.83 g/kg | Weight, height | Kidney disease. Suggest 1.2-1.6 g/kg, using the weight at BMI 25 if heavier **[I]** | Small |
| **Plateau or water?** | Weight rises at weekends and falls on weekdays ([Orsama 2014, abstract](https://pubmed.ncbi.nlm.nih.gov/24504358/)). Early plateaus are mostly lapses in adherence, not a slowed metabolism, in a modelling study ([Thomas 2014, abstract](https://pubmed.ncbi.nlm.nih.gov/25080458/)) | 28 days, frequent weigh-ins | False alarms lead to needless cuts. Speak only if the slope's 95 % range excludes half the planned pace **[I]** | Medium |
| **Foods that fit what is left** | None found; practical value only | Own Foods, usual amounts | Can push eating to "use up" calories. Show only on request | Medium |
| **Repeated meals by time of day** | People who repeated Foods more lost more weight; 112 people, observational ([Hagerman 2026, abstract](https://pubmed.ncbi.nlm.nih.gov/41885884/)). Main gain is faster logging | Entries by Meal Slot | Very low | Small |
| **Weekly energy balance** | Mixed. In the same study steadier days went with more loss, but so did larger weekend differences | 7 Days | Starving to "pay back" a big day. Show the 7-day average; never lower tomorrow's Target | Small |
| **Nutrient gaps with Foods that fill them** | One year of records: on average 31 days were needed to estimate a person's energy intake within 10 %, and 433 for vitamin A ([Basiotis 1987, abstract](https://pubmed.ncbi.nlm.nih.gov/3655942/)) | 14+ complete Days, supplements | An Unknown amount looks like a gap. Require most of the energy to have known values; say "logged intake is low", never "deficient" | Medium |
| **Diet breaks** | 12 trials, 881 people: no difference in weight or fat, smaller fall in resting energy use ([meta-analysis, abstract](https://pubmed.ncbi.nlm.nih.gov/38193357/)). One trial in men found more loss ([MATADOR, abstract](https://pubmed.ncbi.nlm.nih.gov/28925405/)) | Goal | Delays the date. Offer as a "pause", not a booster | Small |

Calorie tracking itself is associated with more eating concern and dietary restraint in students ([Simpson 2017, abstract](https://pubmed.ncbi.nlm.nih.gov/28214452/)). The study cannot show cause, but it argues for neutral wording and no red "over" alarms **[I]**.

## Not verified

- **DAG S3 guideline (AWMF 050-001, 2024):** the site blocked automated access. Secondary reports give a 500-600 kcal deficit; not checked.
- **ACSM 2009 position stand:** abstract only. It covers activity and gives no rate of loss.
- **EFSA:** I did not open its protein opinion. 0.83 g/kg is the value already in `References.kt`. The [energy opinion's abstract](https://doi.org/10.2903/j.efsa.2013.3005) confirms the activity factors 1.4-2.0. I found no EFSA advice on rate of loss.
- **NICE NG69 (eating disorders):** access refused.
- **Hall & Chow 2011 and Sanghvi 2015:** full texts could not be opened. The equations above come from the 2011 Lancet appendix, which I read.
- **NIDDK planner:** I read its description, not its internal limits.
