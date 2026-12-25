// Adapted from https://github.com/lnreader/lnreader
// Copyright (c) 2021 Rajarshee Chatterjee, MIT
import './builtins.js';
import './promise.js';
import { waitFor } from './event-loop.js';
import './web.js';
import dayjs from 'dayjs';
import { toAscii } from './ascii.js';
import { isUrlAbsolute, requireModule } from './modules.js';

let plugin;

globalThis.window = globalThis;
globalThis.self = globalThis;
globalThis.global = globalThis;

function load(code) {
  const module = { exports: {} };
  new Function('require', 'module', 'exports', code)(requireModule, module, module.exports);
  const exported = module.exports.default || module.exports;
  plugin = typeof exported === 'function' ? new exported() : exported;
  if (typeof plugin.popularNovels !== 'function') throw new Error('This is not a novel plugin');
  return describe();
}

/** What the app has to know about a plugin before it is used. */
function describe() {
  const { id, name, version, site, filters, pluginSettings, imageRequestInit } = plugin;
  return {
    id,
    name,
    version,
    site,
    filters: entriesOf(filters),
    settings: entriesOf(pluginSettings),
    imageHeaders: (imageRequestInit && imageRequestInit.headers) || {},
  };
}

/** As a list, since the order they are shown in matters. */
const entriesOf = fields => Object.keys(fields || {}).map(key => ({ key, ...fields[key] }));

function defaultFilters() {
  const filters = {};
  Object.keys(plugin.filters || {}).forEach(key => {
    const { type, value } = plugin.filters[key];
    filters[key] = { type, value };
  });
  return filters;
}

const listOf = novels =>
  (novels || [])
    .filter(novel => novel && novel.path !== undefined && novel.path !== null && novel.name)
    .map(({ name, path, cover }) => ({ name: String(name).trim(), path: String(path), cover: cover || null }));

const timeOf = value => {
  if (!value) return 0;
  const time = dayjs(value).valueOf();
  return Number.isNaN(time) ? 0 : time;
};

const urlOf = (path, isNovel) => {
  if (isUrlAbsolute(path)) return path;
  return typeof plugin.resolveUrl === 'function' ? plugin.resolveUrl(path, isNovel) : plugin.site + path;
};

const chaptersOf = chapters =>
  (chapters || [])
    .filter(chapter => chapter && chapter.path !== undefined && chapter.path !== null)
    .map(({ name, path, chapterNumber, releaseTime, scanlator }) => ({
      name: String(name || '').trim(),
      path: String(path),
      number: typeof chapterNumber === 'number' && Number.isFinite(chapterNumber) ? chapterNumber : null,
      time: timeOf(releaseTime),
      scanlator: Array.isArray(scanlator) ? scanlator.join(', ') : scanlator || null,
      url: urlOf(path, false),
    }));

/** How many pages of chapters are asked for at the same time. */
const PAGES_AT_ONCE = 4;

async function chaptersOnPages(path, pages) {
  const chapters = [];
  for (let start = 0; start < pages.length; start += PAGES_AT_ONCE) {
    const batch = pages.slice(start, start + PAGES_AT_ONCE);
    const results = await Promise.all(batch.map(page => plugin.parsePage(path, String(page))));
    results.forEach(result => chapters.push(...chaptersOf(result && result.chapters)));
  }
  return chapters;
}

const methods = {
  async popular({ page, latest, filters }) {
    const chosen = Object.assign(defaultFilters(), filters);
    return listOf(await plugin.popularNovels(page, { showLatestNovels: latest, filters: chosen }));
  },

  async search({ query, page }) {
    return listOf(await plugin.searchNovels(query, page));
  },

  async novel({ path, withChapters }) {
    const novel = await plugin.parseNovel(path);
    if (!novel) throw new Error('The novel was not found');
    const chapters = chaptersOf(novel.chapters);
    const pages = Number(novel.totalPages) || 0;
    if (withChapters && pages > 0 && typeof plugin.parsePage === 'function') {
      const first = chapters.length > 0 ? 2 : 1;
      const missing = Array.from({ length: Math.max(0, pages - first + 1) }, (_, index) => first + index);
      chapters.push(...(await chaptersOnPages(path, missing)));
    }
    const { name, cover, genres, summary, author, artist, status } = novel;
    return {
      name: name ? String(name).trim() : null,
      cover: cover || null,
      genres: Array.isArray(genres) ? genres.join(',') : genres || null,
      summary: summary || null,
      author: author || null,
      artist: artist || null,
      status: status || null,
      url: urlOf(path, true),
      chapters,
    };
  },

  async chapter({ path }) {
    return String((await plugin.parseChapter(path)) || '');
  },
};

function answer(action) {
  let result;
  try {
    result = { value: action() };
  } catch (error) {
    result = { error: String((error && error.message) || error) };
  }
  return toAscii(result);
}

globalThis.folivai = {
  load: code => answer(() => load(code)),
  call: (method, args) => answer(() => waitFor(methods[method](args))),
};
