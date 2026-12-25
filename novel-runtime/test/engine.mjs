// Runs the runtime in the engine family the app uses, without doing the jobs of native promises, as the app does.
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { getQuickJS } from 'quickjs-emscripten';

const QuickJS = await getQuickJS();
const code = readFileSync(new URL('../../app/src/main/assets/novel-plugins/runtime.js', import.meta.url), 'utf8');

// The engine of the app is older than the one here, and has none of these
const REMOVE_NEWER = `
  delete Object.hasOwn; delete Object.groupBy; delete Map.groupBy; delete Array.fromAsync;
  ['at', 'findLast', 'findLastIndex', 'toReversed', 'toSorted', 'toSpliced', 'with'].forEach(name => {
    delete Array.prototype[name];
    delete Object.getPrototypeOf(Uint8Array.prototype)[name];
  });
  ['at', 'isWellFormed', 'toWellFormed'].forEach(name => delete String.prototype[name]);
`;

export class Engine {
  constructor({ respond = respondOverNetwork } = {}) {
    this.context = QuickJS.newContext();
    this.storage = new Map();
    this.log = [];
    const waiting = [];
    const bodies = new Map();
    let last = 0;
    const text = value => value.replace(/^\ufeff/, '');
    this.#set('host', {
      startRequest: json => {
        last += 1;
        waiting.push([last, JSON.parse(json)]);
        return String(last);
      },
      awaitResponse: () => {
        const next = waiting.shift();
        if (next === undefined) return '';
        const [id, request] = next;
        try {
          const { body, ...rest } = respond(request);
          bodies.set(String(id), body);
          return JSON.stringify({ id: String(id), ...rest });
        } catch (error) {
          return JSON.stringify({ id: String(id), error: error.message });
        }
      },
      bodyText: (id, charset) => JSON.stringify(text(new TextDecoder(charset || 'utf-8').decode(bodies.get(id)))),
      bodyBytes: id => bodies.get(id).toString('base64'),
      decode: (base64, charset) => JSON.stringify(new TextDecoder(charset).decode(Buffer.from(base64, 'base64'))),
      encode: json => Buffer.from(JSON.parse(json)).toString('base64'),
      readStorage: key => this.storage.get(key) || '',
      writeStorage: (key, value) => {
        if (value === '') this.storage.delete(key);
        else this.storage.set(key, value);
      },
      storageKeys: () => `[${[...this.storage.keys()].join(',')}]`,
      log: json => {
        this.log.push(JSON.parse(json));
      },
      timeZone: () => 'Etc/UTC',
    });
    this.evaluate(REMOVE_NEWER);
    this.evaluate(code);
  }

  #set(name, functions) {
    const context = this.context;
    const object = context.newObject();
    Object.entries(functions).forEach(([key, action]) => {
      const handle = context.newFunction(key, (...args) => {
        const result = action(...args.map(arg => context.dump(arg)));
        return result === undefined ? context.undefined : context.newString(result);
      });
      context.setProp(object, key, handle);
      handle.dispose();
    });
    context.setProp(context.global, name, object);
    object.dispose();
  }

  evaluate(script) {
    const result = this.context.unwrapResult(this.context.evalCode(script));
    const value = this.context.dump(result);
    result.dispose();
    return value;
  }

  #ask(expression) {
    const answer = JSON.parse(this.evaluate(expression));
    if (answer.error !== undefined) throw new Error(answer.error);
    return answer.value;
  }

  load(plugin) {
    return this.#ask(`folivai.load(${JSON.stringify(plugin)})`);
  }

  call(method, args) {
    return this.#ask(`folivai.call(${JSON.stringify(method)}, ${JSON.stringify(args)})`);
  }

  close() {
    this.context.dispose();
  }
}

export function respondOverNetwork({ url, method, headers, text, bytes, form, type }) {
  const args = ['-sSL', '--compressed', '-m', '20', '-i', '-w', '\n%{url_effective}', '-X', method];
  headers.forEach(([name, value]) => args.push('-H', `${name}: ${value}`));
  if (!headers.some(([name]) => /^user-agent$/i.test(name))) {
    args.push('-A', 'Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Mobile Safari/537.36');
  }
  if (form) form.forEach(([name, value]) => args.push('--form-string', `${name}=${value}`));
  if (text !== undefined) {
    if (!headers.some(([name]) => /^content-type$/i.test(name))) args.push('-H', `Content-Type: ${type}`);
    args.push('--data-raw', text);
  }
  if (bytes !== undefined) args.push('--data-binary', '@-');
  const output = execFileSync('curl', [...args, '--', url], {
    maxBuffer: 64 << 20,
    input: bytes === undefined ? undefined : Buffer.from(bytes, 'base64'),
  });
  const end = output.lastIndexOf('\n');
  let start = 0;
  let head = '';
  // One head for every redirect
  while (output.subarray(start, start + 5).toString() === 'HTTP/') {
    const next = output.indexOf('\r\n\r\n', start);
    head = output.subarray(start, next).toString('latin1');
    start = next + 4;
  }
  const [status, ...lines] = head.split('\r\n');
  return {
    status: Number(status.split(' ')[1]),
    headers: lines.map(line => [line.slice(0, line.indexOf(':')), line.slice(line.indexOf(':') + 1).trim()]),
    url: output.subarray(end + 1).toString(),
    body: output.subarray(start, end),
  };
}
