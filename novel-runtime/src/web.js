// The parts of a browser that plugins use, on top of what the app offers as `host`.
import URLImpl from 'core-js-pure/web/url';
import URLSearchParamsImpl from 'core-js-pure/web/url-search-params';
import { toAscii } from './ascii.js';
import { send } from './event-loop.js';

const ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
const VALUES = new Uint8Array(128);
for (let i = 0; i < ALPHABET.length; i++) VALUES[ALPHABET.charCodeAt(i)] = i;

export function toBase64(bytes) {
  let text = '';
  for (let i = 0; i < bytes.length; i += 3) {
    const chunk = (bytes[i] << 16) | ((bytes[i + 1] || 0) << 8) | (bytes[i + 2] || 0);
    text += ALPHABET[chunk >> 18] + ALPHABET[(chunk >> 12) & 63];
    text += i + 1 < bytes.length ? ALPHABET[(chunk >> 6) & 63] : '=';
    text += i + 2 < bytes.length ? ALPHABET[chunk & 63] : '=';
  }
  return text;
}

export function fromBase64(encoded) {
  const text = String(encoded).replace(/[\s=]/g, '');
  if (/[^A-Za-z0-9+/]/.test(text)) throw new Error('Invalid base64');
  const bytes = new Uint8Array(Math.floor((text.length * 3) / 4));
  let position = 0;
  for (let i = 0; i < text.length; i += 4) {
    const code = offset => (i + offset < text.length ? VALUES[text.charCodeAt(i + offset)] : 0);
    const chunk = (code(0) << 18) | (code(1) << 12) | (code(2) << 6) | code(3);
    if (position < bytes.length) bytes[position++] = chunk >> 16;
    if (position < bytes.length) bytes[position++] = (chunk >> 8) & 255;
    if (position < bytes.length) bytes[position++] = chunk & 255;
  }
  return bytes;
}

export function encodeUtf8(value) {
  const bytes = [];
  for (const symbol of String(value)) {
    let code = symbol.codePointAt(0);
    if (code >= 0xd800 && code <= 0xdfff) code = 0xfffd;
    if (code < 0x80) bytes.push(code);
    else if (code < 0x800) bytes.push(0xc0 | (code >> 6), 0x80 | (code & 63));
    else if (code < 0x10000) bytes.push(0xe0 | (code >> 12), 0x80 | ((code >> 6) & 63), 0x80 | (code & 63));
    else {
      bytes.push(0xf0 | (code >> 18), 0x80 | ((code >> 12) & 63), 0x80 | ((code >> 6) & 63), 0x80 | (code & 63));
    }
  }
  return new Uint8Array(bytes);
}

export function bytesOf(data) {
  if (data === undefined || data === null) return new Uint8Array(0);
  if (data instanceof Uint8Array) return data;
  if (data instanceof ArrayBuffer) return new Uint8Array(data);
  if (ArrayBuffer.isView(data)) return new Uint8Array(data.buffer, data.byteOffset, data.byteLength);
  if (Array.isArray(data)) return Uint8Array.from(data);
  if (data instanceof Blob) return data._bytes();
  return encodeUtf8(data);
}

const decode = (bytes, charset) => JSON.parse(host.decode(toBase64(bytes), charset || 'utf-8'));

globalThis.atob = text => {
  let result = '';
  fromBase64(text).forEach(byte => {
    result += String.fromCharCode(byte);
  });
  return result;
};
globalThis.btoa = text => toBase64(Uint8Array.from(String(text), character => character.charCodeAt(0)));

globalThis.TextEncoder = class TextEncoder {
  get encoding() {
    return 'utf-8';
  }

  encode(text = '') {
    return encodeUtf8(text);
  }
};

globalThis.TextDecoder = class TextDecoder {
  constructor(encoding = 'utf-8') {
    this.encoding = String(encoding).toLowerCase();
    // Compiled plugins take the method off its object
    this.decode = data => decode(bytesOf(data), this.encoding).replace(/^\ufeff/, '');
  }
};

class Blob {
  constructor(parts = [], options = {}) {
    this.type = options.type || '';
    this._parts = parts;
  }

  _bytes() {
    const parts = this._parts.map(bytesOf);
    const bytes = new Uint8Array(parts.reduce((sum, part) => sum + part.length, 0));
    let position = 0;
    parts.forEach(part => {
      bytes.set(part, position);
      position += part.length;
    });
    return bytes;
  }

  get size() {
    return this._bytes().length;
  }

  _text(charset) {
    return decode(this._bytes(), charset);
  }

  text() {
    return Promise.resolve(this._text());
  }

  arrayBuffer() {
    return Promise.resolve(this._bytes().buffer);
  }
}

/** The body of a response, which stays in the app until someone asks for its bytes. */
class ResponseBlob extends Blob {
  constructor(id, type) {
    super([], { type });
    this._id = id;
  }

  _bytes() {
    return fromBase64(host.bodyBytes(this._id));
  }

  _text(charset) {
    return JSON.parse(host.bodyText(this._id, charset || ''));
  }
}

globalThis.Blob = Blob;
globalThis.File = class File extends Blob {
  constructor(parts, name, options) {
    super(parts, options);
    this.name = name;
  }
};

globalThis.FileReader = class FileReader {
  _finish(read) {
    queueMicrotask(() => {
      try {
        this.result = read();
      } catch (error) {
        this.error = error;
        if (this.onerror) this.onerror(error);
        if (this.onloadend) this.onloadend({ target: this });
        return;
      }
      if (this.onload) this.onload({ target: this });
      if (this.onloadend) this.onloadend({ target: this });
    });
  }

  readAsText(blob, charset) {
    this._finish(() => blob._text(charset || 'utf-8'));
  }

  readAsArrayBuffer(blob) {
    this._finish(() => blob._bytes().buffer);
  }

  readAsDataURL(blob) {
    this._finish(() => `data:${blob.type || 'application/octet-stream'};base64,${toBase64(blob._bytes())}`);
  }
};

const entriesOf = source => {
  if (!source) return [];
  if (source instanceof Headers) return Array.from(source.entries());
  return Array.isArray(source) ? source : Object.keys(source).map(name => [name, source[name]]);
};

class Headers {
  constructor(source) {
    this._values = new Map();
    entriesOf(source).forEach(([name, value]) => this.append(name, value));
  }

  append(name, value) {
    const current = this.get(name);
    this.set(name, current === null ? value : `${current}, ${value}`);
  }

  set(name, value) {
    this._values.set(String(name).toLowerCase(), [String(name), String(value)]);
  }

  get(name) {
    const entry = this._values.get(String(name).toLowerCase());
    return entry === undefined ? null : entry[1];
  }

  has(name) {
    return this._values.has(String(name).toLowerCase());
  }

  delete(name) {
    this._values.delete(String(name).toLowerCase());
  }

  forEach(action, self) {
    this._values.forEach(([, value], name) => action.call(self, value, name, this));
  }

  getSetCookie() {
    const cookies = this.get('set-cookie');
    return cookies === null ? [] : cookies.split(/, (?=[^;,\s]+=)/);
  }

  *entries() {
    for (const [name, [, value]] of this._values) yield [name, value];
  }

  *keys() {
    yield* this._values.keys();
  }

  *values() {
    for (const [, value] of this.entries()) yield value;
  }

  [Symbol.iterator]() {
    return this.entries();
  }
}
globalThis.Headers = Headers;

class FormData {
  constructor() {
    this._entries = [];
  }

  append(name, value) {
    this._entries.push([String(name), value instanceof Blob ? value : String(value)]);
  }

  set(name, value) {
    this.delete(name);
    this.append(name, value);
  }

  get(name) {
    const entry = this._entries.find(([key]) => key === String(name));
    return entry === undefined ? null : entry[1];
  }

  getAll(name) {
    return this._entries.filter(([key]) => key === String(name)).map(([, value]) => value);
  }

  has(name) {
    return this.get(name) !== null;
  }

  delete(name) {
    this._entries = this._entries.filter(([key]) => key !== String(name));
  }

  forEach(action) {
    this._entries.forEach(([name, value]) => action(value, name, this));
  }

  entries() {
    return this._entries[Symbol.iterator]();
  }

  [Symbol.iterator]() {
    return this.entries();
  }
}
globalThis.FormData = FormData;

globalThis.URL = URLImpl;
globalThis.URLSearchParams = URLSearchParamsImpl;

class AbortSignal {
  constructor() {
    this.aborted = false;
    this.reason = undefined;
    this.onabort = null;
    this._listeners = [];
  }

  addEventListener(type, listener) {
    if (type === 'abort') this._listeners.push(listener);
  }

  removeEventListener(type, listener) {
    this._listeners = this._listeners.filter(other => other !== listener);
  }

  throwIfAborted() {
    if (this.aborted) throw this.reason;
  }

  _abort(reason) {
    if (this.aborted) return;
    this.aborted = true;
    this.reason = reason === undefined ? abortError('Aborted') : reason;
    if (this.onabort) this.onabort({ type: 'abort' });
    this._listeners.forEach(listener => listener({ type: 'abort' }));
  }

  static timeout(delay) {
    const signal = new AbortSignal();
    setTimeout(() => signal._abort(abortError('Timed out')), delay);
    return signal;
  }
}

function abortError(message) {
  const error = new Error(message);
  error.name = 'AbortError';
  return error;
}

globalThis.AbortSignal = AbortSignal;
globalThis.AbortController = class AbortController {
  constructor() {
    this.signal = new AbortSignal();
  }

  abort(reason) {
    this.signal._abort(reason);
  }
};

class Response {
  constructor(body, { status = 200, statusText = '', headers, url = '' } = {}) {
    this._blob = body instanceof Blob ? body : new Blob(body === undefined || body === null ? [] : [body]);
    this.status = status;
    this.statusText = statusText;
    this.ok = status >= 200 && status < 300;
    this.headers = headers instanceof Headers ? headers : new Headers(headers);
    this.url = url;
    this.redirected = false;
    this.bodyUsed = false;
  }

  _read(read) {
    this.bodyUsed = true;
    return new Promise(resolve => resolve(read()));
  }

  text() {
    return this._read(() => this._blob._text());
  }

  json() {
    return this._read(() => JSON.parse(this._blob._text()));
  }

  blob() {
    return this._read(() => this._blob);
  }

  arrayBuffer() {
    return this._read(() => this._blob._bytes().buffer);
  }

  clone() {
    return new Response(this._blob, this);
  }
}
globalThis.Response = Response;

function bodyOf(body) {
  if (body === undefined || body === null) return {};
  if (body instanceof FormData) {
    return { form: body._entries.map(([name, value]) => [name, value instanceof Blob ? value._text() : value]) };
  }
  if (body instanceof URLSearchParamsImpl) {
    return { text: body.toString(), type: 'application/x-www-form-urlencoded;charset=UTF-8' };
  }
  if (typeof body === 'string') return { text: body, type: 'text/plain;charset=UTF-8' };
  if (body instanceof Blob || body instanceof ArrayBuffer || ArrayBuffer.isView(body)) {
    return { bytes: toBase64(bytesOf(body)), type: body.type || 'application/octet-stream' };
  }
  return { text: String(body), type: 'text/plain;charset=UTF-8' };
}

globalThis.fetch = (input, init = {}) =>
  new Promise((resolve, reject) => {
    const signal = init.signal;
    if (signal && signal.aborted) throw signal.reason;
    const url = typeof input === 'object' && input.url ? input.url : String(input);
    const headers = Array.from(new Headers(init.headers)._values.values());
    const request = {
      url,
      method: String(init.method || 'GET').toUpperCase(),
      headers,
      followRedirects: init.redirect !== 'manual',
      ...bodyOf(init.body),
    };
    if (signal) signal.addEventListener('abort', () => reject(signal.reason));
    send(request).then(answer => {
      const body = new ResponseBlob(answer.id, new Headers(answer.headers).get('content-type') || '');
      const response = new Response(body, answer);
      response.redirected = answer.url !== url;
      resolve(response);
    }, reject);
  });

const printed = value => {
  if (typeof value === 'string') return value;
  if (value instanceof Error) return `${value.name}: ${value.message}`;
  try {
    return JSON.stringify(value);
  } catch (_) {
    return String(value);
  }
};
const log = (...values) => host.log(toAscii(values.map(printed).join(' ').slice(0, 2000)));
globalThis.console = { log, info: log, debug: log, warn: log, error: log, trace: log };

if (typeof Intl === 'undefined') {
  globalThis.Intl = {
    DateTimeFormat: () => ({
      resolvedOptions: () => ({ timeZone: host.timeZone(), locale: 'en-US' }),
      format: date => new Date(date).toISOString(),
    }),
    NumberFormat: () => ({ format: String }),
  };
}

globalThis.structuredClone = globalThis.structuredClone || (value => JSON.parse(JSON.stringify(value)));
