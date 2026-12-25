// node test/load.mjs <folder of plugins>: loads each of them
import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { Engine } from './engine.mjs';

const folder = process.argv[2];
const files = readdirSync(folder).filter(name => name.endsWith('.js'));
const failures = [];
const started = Date.now();
files.forEach(file => {
  const engine = new Engine();
  try {
    engine.load(readFileSync(join(folder, file), 'utf8'));
  } catch (error) {
    failures.push(`${file}: ${error.message}`);
  }
  engine.close();
});
console.log(`${files.length - failures.length} of ${files.length} load, ${Math.round((Date.now() - started) / files.length)} ms each`);
failures.forEach(failure => console.log(failure));
process.exitCode = failures.length === 0 ? 0 : 1;
