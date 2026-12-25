// node test/live.mjs <plugin.js>...: opens the first popular novel of each and its first chapter
import { readFileSync } from 'node:fs';
import { basename } from 'node:path';
import { Engine } from './engine.mjs';

process.argv.slice(2).forEach(file => {
  const engine = new Engine();
  const steps = [];
  try {
    engine.load(readFileSync(file, 'utf8'));
    const novels = engine.call('popular', { page: 1, latest: false, filters: {} });
    steps.push(`${novels.length} novels`);
    const novel = engine.call('novel', { path: novels[0].path, withChapters: false });
    steps.push(`"${novel.name}", ${novel.chapters.length} chapters, dated ${novel.chapters.filter(it => it.time > 0).length}`);
    const chapter = engine.call('chapter', { path: novel.chapters[0].path });
    steps.push(`${chapter.length} characters`);
    const word = novel.name.split(/\s+/).find(it => it.length > 3) || novel.name;
    steps.push(`${engine.call('search', { query: word, page: 1 }).length} found for "${word}"`);
  } catch (error) {
    steps.push(`FAILED ${error.message}`);
  }
  console.log(`${basename(file)}: ${steps.join(' | ')}`.slice(0, 260));
  engine.close();
});
