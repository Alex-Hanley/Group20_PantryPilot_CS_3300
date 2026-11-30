# Meal-plan contract (MMF 3 ↔ MMF 4)

This is the data shape that AI meal planning (MMF 3) produces and that shopping-list
reconciliation (MMF 4) consumes. The Java models are in
`backend/src/main/java/edu/gatech/cs3300/pantrypilot/mealplan/`.

**Status: proposed.** It becomes the agreed contract once the MMF 4 owner approves this PR.

## Request: `MealPlanRequest`

```json
{
  "servings": 4,
  "mealTypes": ["LUNCH", "DINNER"],
  "maxPrepMinutes": 45,
  "exclusions": ["peanut", "shellfish"],
  "cuisines": ["Mexican", "Korean"]
}
```

| Field | Rule | Kind |
|---|---|---|
| `servings` | 1–12 | Hard constraint |
| `mealTypes` | At least one of `BREAKFAST`, `LUNCH`, `DINNER`. Duplicates are removed and the list is sorted in that order. | Hard constraint |
| `maxPrepMinutes` | 10–240, applied to every recipe | Hard constraint |
| `exclusions` | Up to 20 items, each up to 40 characters. Foods that must not appear. | Hard constraint |
| `cuisines` | Up to 5 items, each up to 30 characters | Soft preference, never enforced |

A plan always covers exactly **5 days** (`MealPlanRequest.DAYS`). Text is trimmed, blank
entries are dropped, and repeated entries are removed regardless of case.

## Response: `MealPlan`

```json
{
  "days": [
    {
      "day": 1,
      "meals": [
        {
          "mealType": "DINNER",
          "recipe": {
            "name": "Chicken rice bowl",
            "cuisine": "Korean",
            "prepMinutes": 30,
            "servings": 4,
            "ingredients": [
              { "name": "rice", "quantity": 2, "unit": "cup" },
              { "name": "chicken thigh", "quantity": 600, "unit": "g" }
            ],
            "steps": ["Cook the rice.", "Sear the chicken."]
          }
        }
      ]
    }
  ]
}
```

## Ingredient lines (`RecipeIngredient`): what MMF 4 can rely on

For an **approved** plan, every ingredient line has the following properties. The checks are
`MealPlanValidator` in the follow-up PR.

- `name` is not blank. The AI is asked for a generic, singular, lowercase food name
  (`"chicken thigh"`), but matching against pantry item names still has to be done loosely.
- `quantity` is a positive exact decimal (`BigDecimal`). It is the **total for the recipe at
  the plan's servings**, so lines for the same ingredient across recipes can be added after
  unit conversion.
- `unit` is one of `g, kg, ml, l, tsp, tbsp, cup, oz, lb, each` (`RecipeIngredient.UNITS`).
  Pantry items use free-text units, so reconciliation still has to flag pantry units it can't
  convert.

`MealPlan.ingredients()` returns every line in day and meal order. Repeated ingredients are
not merged, because merging (and unit conversion) is reconciliation's job.

Only plans with status `APPROVED` may be reconciled. The service method for reading an
approved plan comes with the draft/approval PR.

## Open questions for MMF 4

1. Is the closed unit list above enough? Adding units later is cheap, but every addition
   needs a conversion rule (or an explicit "unsupported" flag) in reconciliation.
2. Should reconciliation read the plan through `MealPlan.ingredients()` (current proposal) or
   from its own table of ingredient rows copied at approval time?
