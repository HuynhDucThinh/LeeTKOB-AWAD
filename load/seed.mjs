import { spawnSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const sqlPath = resolve(__dirname, 'seed-load-test.sql');

const container = process.env.POSTGRES_CONTAINER || 'leetkob-postgres';
const dbUser = process.env.DB_USERNAME || 'postgres';
const dbName = process.env.POSTGRES_DB || 'leetkob';
const sql = readFileSync(sqlPath, 'utf8');

const result = spawnSync(
  'docker',
  ['exec', '-i', container, 'psql', '-U', dbUser, '-d', dbName, '-v', 'ON_ERROR_STOP=1'],
  {
    input: sql,
    stdio: ['pipe', 'inherit', 'inherit'],
  }
);

if (result.error) {
  console.error('Failed to run docker exec:', result.error.message);
  process.exit(1);
}

if (result.status !== 0) {
  console.error(
    `Load-test seed failed (exit ${result.status}). Ensure container "${container}" is running and Flyway migrations are applied.`
  );
  process.exit(result.status ?? 1);
}

console.log(`Load-test data (80 students + Lab 99) seeded idempotently into ${container}/${dbName}.`);
