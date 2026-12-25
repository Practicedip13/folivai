// Adapted from https://github.com/lnreader/lnreader
// Copyright (c) 2021 Rajarshee Chatterjee, MIT
import { gcm } from '@noble/ciphers/aes.js';
import { bytesToUtf8, utf8ToBytes } from '@noble/ciphers/utils.js';
import { load } from 'cheerio';
import dayjs from 'dayjs';
import { Parser } from 'htmlparser2';
import { toAscii } from './ascii.js';
import * as pluginErrors from './plugin-errors.js';
import { fromBase64, toBase64 } from './web.js';

const NovelStatus = {
  Unknown: 'Unknown',
  Ongoing: 'Ongoing',
  Completed: 'Completed',
  Licensed: 'Licensed',
  PublishingFinished: 'Publishing Finished',
  Cancelled: 'Cancelled',
  OnHiatus: 'On Hiatus',
  STUB: 'STUB',
  Inactive: 'Inactive',
};

const FilterTypes = {
  TextInput: 'Text',
  Picker: 'Picker',
  CheckboxGroup: 'Checkbox',
  Switch: 'Switch',
  ExcludableCheckboxGroup: 'XCheckbox',
  MultiText: 'MultiText',
};

export const isUrlAbsolute = url => /^(\/\/|[a-z][a-z0-9+.-]*:\/\/[^/]*\.)/i.test(url || '');

const DEFAULT_HEADERS = { 'Accept': '*/*', 'Accept-Language': '*', 'Sec-Fetch-Mode': 'cors', 'Cache-Control': 'max-age=0' };

const fetchApi = (url, init = {}) => {
  const headers = new Headers(DEFAULT_HEADERS);
  new Headers(init.headers).forEach((value, name) => headers.set(name, value));
  return fetch(url, { ...init, headers });
};

const fetchText = async (url, init, encoding) => {
  try {
    const response = await fetchApi(url, init);
    if (!response.ok) return '';
    return (await response.blob())._text(encoding || 'utf-8');
  } catch (_) {
    return '';
  }
};

const fetchProto = async (protoInit, url, init) => {
  // Big, and only few plugins need it
  const { parse } = require('protobufjs');
  const root = parse(protoInit.proto).root;
  const Request = root.lookupType(protoInit.requestType);
  if (Request.verify(protoInit.requestData)) throw new Error('Invalid Proto');
  const message = Request.encode(protoInit.requestData).finish();
  const body = new Uint8Array(5 + message.length);
  new DataView(body.buffer).setUint32(1, message.length);
  body.set(message, 5);
  const response = await fetchApi(url, { method: 'POST', ...init, body });
  const payload = new Uint8Array(await response.arrayBuffer());
  const length = new DataView(payload.buffer).getUint32(1);
  return root.lookupType(protoInit.responseType).decode(payload.slice(5, 5 + length));
};

/** What a plugin keeps between uses. The app only has a place to put text in. */
class Storage {
  get(key, raw) {
    const text = host.readStorage(toAscii(key));
    if (text === '') return undefined;
    const item = JSON.parse(text);
    if (item.expires && Date.now() > item.expires) {
      this.delete(key);
      return undefined;
    }
    return raw ? item : item.value;
  }

  set(key, value, expires) {
    const item = { created: new Date(), value, expires: expires instanceof Date ? expires.getTime() : expires };
    host.writeStorage(toAscii(key), toAscii(item));
  }

  delete(key) {
    host.writeStorage(toAscii(key), '');
  }

  getAllKeys() {
    return JSON.parse(host.storageKeys());
  }

  clearAll() {
    this.getAllKeys().forEach(key => this.delete(key));
  }
}

/** Plugins read what a site stored in the browser here, which the app doesn't have. */
const noWebStorage = { get: () => undefined };

const percentEncode = bytes => {
  let text = '';
  bytes.forEach(byte => {
    const character = String.fromCharCode(byte);
    text += /[A-Za-z0-9\-_.!~*'()]/.test(character) ? character : `%${byte.toString(16).toUpperCase().padStart(2, '0')}`;
  });
  return text;
};

const urlencode = {
  encode: (text, charset) => percentEncode(fromBase64(host.encode(toAscii(String(text)), charset || 'utf-8'))),
  decode: (text, charset) => {
    const bytes = [];
    for (let i = 0; i < text.length; i++) {
      if (text[i] === '%') {
        bytes.push(parseInt(text.slice(i + 1, i + 3), 16));
        i += 2;
      } else bytes.push(text.charCodeAt(i));
    }
    return JSON.parse(host.decode(toBase64(Uint8Array.from(bytes)), charset || 'utf-8'));
  },
};

const storage = new Storage();

const modules = {
  'htmlparser2': { Parser },
  'cheerio': { load },
  'dayjs': dayjs,
  'urlencode': urlencode,
  '@libs/novelStatus': { NovelStatus },
  '@libs/filterInputs': { FilterTypes },
  '@libs/isAbsoluteUrl': { isUrlAbsolute },
  '@libs/defaultCover': { defaultCover: '' },
  '@libs/aes': { gcm },
  '@libs/utils': { utf8ToBytes, bytesToUtf8 },
  '@libs/storage': { storage, localStorage: noWebStorage, sessionStorage: noWebStorage },
  '@libs/fetch': { fetchApi, fetchText, fetchProto },
  '@libs/pluginError': pluginErrors,
};

export function requireModule(name) {
  const module = modules[name];
  if (module === undefined) throw new Error(`This plugin needs "${name}", which the app doesn't have`);
  return module;
}
