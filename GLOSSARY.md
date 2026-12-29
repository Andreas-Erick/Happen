# Calorie Counter

A personal food diary that records what someone eats, shows its nutritional content, and helps them steer towards a weight goal.

## Language

### Food

**Food**:
Something edible with known nutrient amounts per 100 g or 100 ml. Generic ("apple") and branded ("Brand X yoghurt") items are both Foods.
_Avoid_: Product, item, ingredient

**Nutrient**:
A measured component of a Food, including energy, macros, vitamins and minerals.
_Avoid_: Metric, value

**Unknown amount**:
A Nutrient amount that the source does not state. It is never the same as zero.
_Avoid_: Missing, empty, 0

**Search Name**:
An extra name a person gives a Food so that they can find it. It does not change what the Food is called.
_Avoid_: Alias, nickname, translation

**Saved Meal**:
A reusable, named combination of Foods and amounts.
_Avoid_: Meal, recipe, template

### Supplements

**Supplement**:
A product taken for its Nutrients rather than eaten as food, with known amounts per Dose. Medicines are not Supplements, and neither is anything taken for its energy or protein, such as protein powder, which is a Food.
_Avoid_: Pill, vitamin, medicine

**Dose**:
The amount of a Supplement taken at one time.
_Avoid_: Portion, serving

**Supplement Entry**:
A record that a Dose was taken on a given Day, with its nutrient amounts fixed at the time of logging.
_Avoid_: Intake, check-off

### Diary

**Entry**:
A record that something was eaten on a given day, with its nutrient amounts fixed at the time of logging.
_Avoid_: Log, item, record

**Quick Add**:
An Entry made by typing an energy amount directly, without choosing a Food.
_Avoid_: Manual entry, custom entry

**Estimate**:
An Entry whose Foods or amounts were proposed by AI and confirmed by the person.
_Avoid_: AI meal, scan

**Meal Slot**:
One of the four fixed parts of a day: breakfast, lunch, dinner or snacks.
_Avoid_: Meal, category

**Day**:
The Entries and Supplement Entries between one local midnight and the next.

**Incomplete Day**:
A past Day on which the person says not everything was logged. It is left out of anything calculated from several Days.
_Avoid_: Missing day, bad day

### Coaching

**Goal**:
The chosen direction for body weight (lose, maintain or gain), with either a pace or a Goal Weight and Goal Date.
_Avoid_: Target, plan

**Goal Weight**:
The body weight at which the Goal is reached, judged by the Weight Trend.
_Avoid_: Target weight, ideal weight

**Goal Date**:
The Day by which the Goal Weight should be reached.
_Avoid_: Deadline

**Kept Weight**:
The body weight a person wants to stay at while the Goal is to maintain, remembered from when maintaining started.
_Avoid_: Goal Weight, ideal weight

**Target**:
The amount of energy or of a Nutrient to aim for in a Day.
_Avoid_: Goal, budget, limit

**Upper Limit**:
The highest long-term daily intake of a Nutrient that is considered safe. For some Nutrients it counts only what comes from Supplements.
_Avoid_: Target, maximum, overdose

**Weight Trend**:
The smoothed course of body weight, with day-to-day fluctuation removed.
_Avoid_: Current weight, average

**Target Adjustment**:
A proposed change to the energy Target, based on intake and Weight Trend. It has no effect until accepted.
_Avoid_: Recalculation, auto-update
