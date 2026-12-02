import { readFileSync, writeFileSync } from 'node:fs';

const required = ['GCP_PROJECT_ID', 'GAE_SERVICE_ACCOUNT', 'CLOUD_SQL_INSTANCE', 'DATABASE_NAME', 'DATABASE_USERNAME', 'DATABASE_PASSWORD'];
const missing = required.filter(name => !process.env[name]?.trim());
if (missing.length) throw new Error(`Missing deployment configuration: ${missing.join(', ')}`);
const output = process.argv[2];
if (!output) throw new Error('Provide the temporary output file path.');
const service = process.env.GAE_SERVICE || 'pantrypilot';
if (!/^[a-z][a-z0-9-]{0,62}$/.test(service)) throw new Error('GAE_SERVICE must be an App Engine service name.');
const params = new URLSearchParams({
  cloudSqlInstance: process.env.CLOUD_SQL_INSTANCE,
  socketFactory: 'com.google.cloud.sql.postgres.SocketFactory',
  cloudSqlRefreshStrategy: 'lazy',
  ipTypes: 'PUBLIC',
});
const variables = {
  DATABASE_URL: `jdbc:postgresql:///${encodeURIComponent(process.env.DATABASE_NAME)}?${params}`,
  DATABASE_USERNAME: process.env.DATABASE_USERNAME,
  DATABASE_PASSWORD: process.env.DATABASE_PASSWORD,
  SESSION_COOKIE_SECURE: 'true',
  MANAGEMENT_HEALTH_DISKSPACE_PATH: '/tmp',
  SERVER_FORWARD_HEADERS_STRATEGY: 'framework',
  SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE: '5',
};
if (process.env.OPENAI_API_KEY) variables.OPENAI_API_KEY = process.env.OPENAI_API_KEY;
const base = readFileSync(new URL('../app.yaml', import.meta.url), 'utf8')
  .replace(/^service:.*$/m, `service: ${JSON.stringify(service)}`);
const lines = Object.entries(variables).map(([key, value]) => `  ${key}: ${JSON.stringify(value)}`);
// JSON string quoting is valid YAML and preserves punctuation and line breaks in secrets.
writeFileSync(output, `${base}service_account: ${JSON.stringify(process.env.GAE_SERVICE_ACCOUNT)}\nenv_variables:\n${lines.join('\n')}\n`, { mode: 0o600, flag: 'wx' });
