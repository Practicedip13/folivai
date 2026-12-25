import { toAscii } from './ascii.js';
import { clearMicrotasks, runMicrotasks } from './promise.js';

const timers = new Map();
const requests = new Map();
let lastTimer = 0;

function addTimer(action, delay, args, interval) {
  lastTimer += 1;
  const wait = Math.max(0, Number(delay) || 0);
  timers.set(lastTimer, { due: Date.now() + wait, action: () => action(...args), interval: interval ? wait : null });
  return lastTimer;
}

globalThis.setTimeout = (action, delay, ...args) => addTimer(action, delay, args, false);
globalThis.setInterval = (action, delay, ...args) => addTimer(action, delay, args, true);
globalThis.setImmediate = (action, ...args) => addTimer(action, 0, args, false);
globalThis.clearTimeout = globalThis.clearInterval = globalThis.clearImmediate = id => {
  timers.delete(id);
};

/** Starts a request in the app. Any number of them run at the same time. */
export function send(request) {
  return new Promise((resolve, reject) => {
    const id = host.startRequest(toAscii(request));
    requests.set(id, { resolve, reject });
  });
}

function nextTimer() {
  let next = null;
  for (const [id, timer] of timers) {
    if (next === null || timer.due < next.due) next = { id, due: timer.due, action: timer.action, interval: timer.interval };
  }
  return next;
}

function runTimer({ id, action, interval }) {
  if (interval === null) {
    timers.delete(id);
  } else {
    timers.get(id).due = Date.now() + Math.max(interval, 1);
  }
  action();
}

/** Waits for the promise, by doing everything that is due until it is settled. */
export function waitFor(promise) {
  let result = null;
  promise.then(
    value => {
      result = { value };
    },
    error => {
      result = { error: error === undefined ? new Error('Unknown error') : error };
    },
  );
  try {
    for (;;) {
      runMicrotasks();
      if (result !== null) break;
      const timer = nextTimer();
      const wait = timer === null ? -1 : Math.max(0, timer.due - Date.now());
      if (requests.size === 0 && timer === null) throw new Error('The plugin stopped without an answer');
      if (wait === 0) {
        runTimer(timer);
        continue;
      }
      const answer = host.awaitResponse(String(wait));
      if (answer === '') continue;
      const response = JSON.parse(answer);
      if (response.cancelled) throw new Error('Cancelled');
      const request = requests.get(response.id);
      requests.delete(response.id);
      if (request === undefined) continue;
      if (response.error === undefined) request.resolve(response);
      else request.reject(new TypeError(response.error));
    }
  } finally {
    timers.clear();
    requests.clear();
    clearMicrotasks();
  }
  if (result.error !== undefined) throw result.error;
  return result.value;
}
