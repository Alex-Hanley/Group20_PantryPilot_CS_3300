import { describe, expect, it } from 'vitest';
import { blankForm, buildRequest, describeAttempts, describePath, formatIngredient, formatQuantity, formFromRequest,
  parseList, summarizeRequest, type Attempt, type PlanForm } from './mealPlan';

const form = (changes: Partial<PlanForm> = {}): PlanForm => ({ ...blankForm, ...changes });

describe('parseList', () => {
  it('splits on commas and newlines, trims, and drops blanks', () => {
    expect(parseList(' peanut, shellfish\n\n dairy ,')).toEqual(['peanut', 'shellfish', 'dairy']);
  });

  it('removes repeats regardless of case and keeps the first spelling', () => {
    expect(parseList('Thai, thai, THAI, Mexican')).toEqual(['Thai', 'Mexican']);
  });

  it('returns nothing for an empty field', () => {
    expect(parseList('   ')).toEqual([]);
  });
});

describe('buildRequest', () => {
  it('builds a request with numbers, cleaned lists, and meals in day order', () => {
    expect(buildRequest(form({ servings: ' 4 ', mealTypes: ['DINNER', 'BREAKFAST'], maxPrepMinutes: '30',
      exclusions: 'peanut, Peanut', cuisines: 'Italian' }))).toEqual({
      request: { servings: 4, mealTypes: ['BREAKFAST', 'DINNER'], maxPrepMinutes: 30, exclusions: ['peanut'], cuisines: ['Italian'] },
    });
  });

  it('accepts the limits themselves', () => {
    expect(buildRequest(form({ servings: '1', maxPrepMinutes: '240' }))).toHaveProperty('request');
    expect(buildRequest(form({ servings: '12', maxPrepMinutes: '10' }))).toHaveProperty('request');
  });

  it('reports every problem at once', () => {
    expect(buildRequest(form({ servings: '0', maxPrepMinutes: '2.5', mealTypes: [] }))).toEqual({ errors: [
      'Servings must be between 1 and 12.', 'Maximum prep time must be a whole number.', 'Choose at least one meal.',
    ] });
  });

  it('rejects blank and out-of-range numbers', () => {
    expect(buildRequest(form({ servings: '' }))).toEqual({ errors: ['Servings must be a whole number.'] });
    expect(buildRequest(form({ maxPrepMinutes: '241' }))).toEqual({ errors: ['Maximum prep time must be between 10 and 240.'] });
  });

  it('enforces the list sizes and entry lengths the server enforces', () => {
    const many = Array.from({ length: 21 }, (_, i) => `food${i}`).join(',');
    expect(buildRequest(form({ exclusions: many }))).toEqual({ errors: ['List at most 20 foods to avoid.'] });
    expect(buildRequest(form({ cuisines: 'a,b,c,d,e,f' }))).toEqual({ errors: ['List at most 5 cuisines.'] });
    expect(buildRequest(form({ exclusions: 'x'.repeat(41) }))).toEqual({ errors: [
      `"${'x'.repeat(41)}" is too long; keep each food to avoid under 41 characters.`,
    ] });
    expect(buildRequest(form({ exclusions: 'x'.repeat(40), cuisines: 'y'.repeat(30) }))).toHaveProperty('request');
  });

  it('round-trips through formFromRequest', () => {
    const built = buildRequest(form({ exclusions: 'peanut, dairy', cuisines: 'Thai' }));
    if (!('request' in built)) throw new Error('expected a request');
    expect(buildRequest(formFromRequest(built.request))).toEqual(built);
  });
});

describe('display helpers', () => {
  it('turns validator paths into day and meal numbers', () => {
    expect(describePath('days[2].meals[0].recipe.prepMinutes')).toBe('Day 3, meal 1');
    expect(describePath('days[4]')).toBe('Day 5');
    expect(describePath('days')).toBe('Whole plan');
  });

  it('formats quantities and units', () => {
    expect(formatQuantity(0.333333)).toBe('0.33');
    expect(formatQuantity(200)).toBe('200');
    expect(formatIngredient({ name: 'egg', quantity: 2, unit: 'each' })).toBe('2 × egg');
    expect(formatIngredient({ name: 'rice', quantity: 1.5, unit: 'cup' })).toBe('1.5 cup rice');
  });

  it('summarizes a request in one line', () => {
    expect(summarizeRequest({ servings: 1, mealTypes: ['LUNCH', 'DINNER'], maxPrepMinutes: 30, exclusions: ['peanut'], cuisines: ['Thai'] }))
      .toBe('1 serving · Lunch, Dinner · ≤ 30 min · Thai · no peanut');
    expect(summarizeRequest({ servings: 2, mealTypes: ['DINNER'], maxPrepMinutes: 45, exclusions: [], cuisines: [] }))
      .toBe('2 servings · Dinner · ≤ 45 min');
  });
});

describe('describeAttempts', () => {
  const valid: Attempt = { number: 2, outcome: 'VALID', violations: [] };
  const broke = (count: number): Attempt => ({ number: 1, outcome: 'INVALID',
    violations: Array.from({ length: count }, () => ({ path: 'days[0]', message: 'x' })) });

  it('says when the first plan passed', () => {
    expect(describeAttempts([{ ...valid, number: 1 }])).toBe('The AI\'s first plan passed every check.');
  });

  it('says what the repair fixed', () => {
    expect(describeAttempts([broke(1), valid])).toBe('The first plan broke 1 rule; the AI fixed it on attempt 2.');
    expect(describeAttempts([broke(3), valid])).toBe('The first plan broke 3 rules; the AI fixed it on attempt 2.');
    expect(describeAttempts([{ number: 1, outcome: 'MALFORMED', violations: [] }, valid]))
      .toBe('The first answer could not be read; the AI fixed it on attempt 2.');
  });

  it('says when the AI gave up', () => {
    expect(describeAttempts([broke(2), { ...broke(1), number: 2 }])).toBe('The AI tried 2 times and could not meet every constraint.');
    expect(describeAttempts([])).toBe('');
  });
});
