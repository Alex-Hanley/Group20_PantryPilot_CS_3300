import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, rmSync, statSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { spawnSync } from 'node:child_process';

const config = {
  GCP_PROJECT_ID: 'test-project', GAE_SERVICE: 'pantrypilot',
  GAE_SERVICE_ACCOUNT: 'runtime@test-project.iam.gserviceaccount.com',
  CLOUD_SQL_INSTANCE: 'test-project:us-central1:pantry', DATABASE_NAME: 'pantrypilot',
  DATABASE_USERNAME: 'pantry', DATABASE_PASSWORD: 'special: "quotes"\nsecond line # text',
};
function render(env, check) {
  const dir = mkdtempSync(join(tmpdir(), 'pantry-config-'));
  try {
    const path = join(dir, 'app.yaml');
    const result = spawnSync(process.execPath, ['scripts/render-app-engine-config.mjs', path], { env, encoding: 'utf8' });
    check(result, path);
  } finally { rmSync(dir, { recursive: true, force: true }); }
}
test('generated configuration preserves secrets without printing them', () => {
  render(config, (result, path) => {
    assert.equal(result.status, 0, result.stderr);
    assert.equal(result.stdout, '');
    assert.equal(result.stderr, '');
    const text = readFileSync(path, 'utf8');
    const password = text.split('\n').find(line => line.startsWith('  DATABASE_PASSWORD: '));
    assert.equal(JSON.parse(password.slice('  DATABASE_PASSWORD: '.length)), config.DATABASE_PASSWORD);
    assert.match(text, /cloudSqlRefreshStrategy=lazy/);
    assert.match(text, /MANAGEMENT_HEALTH_DISKSPACE_PATH: "\/tmp"/);
    assert.match(text, /service: "pantrypilot"/);
    assert.equal(statSync(path).mode & 0o777, 0o600);
  });
});
test('missing database credentials stop deployment without writing a file', () => {
  render({ ...config, DATABASE_PASSWORD: '' }, (result) => {
    assert.notEqual(result.status, 0);
    assert.match(result.stderr, /Missing deployment configuration: DATABASE_PASSWORD/);
  });
});
test('service name cannot inject YAML fields', () => {
  render({ ...config, GAE_SERVICE: 'pantry\nenv: flex' }, result => assert.notEqual(result.status, 0));
});
