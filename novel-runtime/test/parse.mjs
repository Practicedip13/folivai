// node test/parse.mjs <royalroad.js>: lists the novels of a page that uses the streaming parser
import assert from 'node:assert';
import { readFileSync } from 'node:fs';
import { Engine } from './engine.mjs';

const page = `<div class="fiction-list-item row"><figure><a href="/fiction/21220/mother-of-learning">
  <img src="https://example.com/cover.jpg" alt="Mother of Learning"></a></figure></div>`;
const respond = ({ url }) => ({ status: 200, statusText: 'OK', headers: [], url, body: Buffer.from(page) });
const engine = new Engine({ respond });
engine.load(readFileSync(process.argv[2], 'utf8'));
assert.deepStrictEqual(engine.call('popular', { page: 1, latest: false, filters: {} }), [
  { name: 'Mother of Learning', path: 'fiction/21220', cover: 'https://example.com/cover.jpg' },
]);
engine.close();
console.log('parses');
