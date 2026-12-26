# 1. An unknown nutrient amount is not zero

Foods often have no data for a nutrient. Counting those as zero would make a diary look low in something that was never measured. So an amount is either a number or unknown, and every total also says how many foods had no data.

All amounts of a food are stored together as 138 values in the order of the BLS table (`domain/Amounts.kt`). `AmountsTest` fixes that order.

**Consequences**

- Totals read "at least" when part of the data is missing.
- Adding, removing or reordering nutrients needs a migration of every stored food and entry.
- `BlsFoods` copies the food table once. A rebuilt table needs a new file name.
