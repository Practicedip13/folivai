// The engine doesn't run the jobs of native promises, so these have a queue that event-loop.js empties.
const queue = [];

export function runMicrotasks() {
  for (let i = 0; i < queue.length; i++) {
    queue[i]();
  }
  queue.length = 0;
}

export function clearMicrotasks() {
  queue.length = 0;
}

const PENDING = 0;
const FULFILLED = 1;
const REJECTED = 2;

function settle(promise, state, value) {
  if (promise._state !== PENDING) return;
  promise._state = state;
  promise._value = value;
  const reactions = promise._reactions;
  promise._reactions = [];
  reactions.forEach(reaction => queue.push(() => reaction(state, value)));
}

function resolveWith(promise, value) {
  if (value === promise) {
    settle(promise, REJECTED, new TypeError('A promise cannot resolve to itself'));
    return;
  }
  if (value !== null && (typeof value === 'object' || typeof value === 'function')) {
    let then;
    try {
      then = value.then;
    } catch (error) {
      settle(promise, REJECTED, error);
      return;
    }
    if (typeof then === 'function') {
      queue.push(() => execute(promise, (resolve, reject) => then.call(value, resolve, reject)));
      return;
    }
  }
  settle(promise, FULFILLED, value);
}

function execute(promise, executor) {
  let isDone = false;
  const once = action => value => {
    if (isDone) return;
    isDone = true;
    action(value);
  };
  const resolve = once(value => resolveWith(promise, value));
  const reject = once(error => settle(promise, REJECTED, error));
  try {
    executor(resolve, reject);
  } catch (error) {
    reject(error);
  }
}

class QueuedPromise {
  constructor(executor) {
    if (typeof executor !== 'function') throw new TypeError('Promise resolver is not a function');
    this._state = PENDING;
    this._value = undefined;
    this._reactions = [];
    execute(this, executor);
  }

  then(onFulfilled, onRejected) {
    return new QueuedPromise((resolve, reject) => {
      const react = (state, value) => {
        const handler = state === FULFILLED ? onFulfilled : onRejected;
        if (typeof handler !== 'function') {
          (state === FULFILLED ? resolve : reject)(value);
          return;
        }
        try {
          resolve(handler(value));
        } catch (error) {
          reject(error);
        }
      };
      if (this._state === PENDING) {
        this._reactions.push(react);
      } else {
        queue.push(() => react(this._state, this._value));
      }
    });
  }

  catch(onRejected) {
    return this.then(undefined, onRejected);
  }

  finally(action) {
    if (typeof action !== 'function') return this.then(action, action);
    return this.then(
      value => QueuedPromise.resolve(action()).then(() => value),
      error =>
        QueuedPromise.resolve(action()).then(() => {
          throw error;
        }),
    );
  }

  static resolve(value) {
    return value instanceof QueuedPromise ? value : new QueuedPromise(resolve => resolve(value));
  }

  static reject(error) {
    return new QueuedPromise((_, reject) => reject(error));
  }

  static withResolvers() {
    const result = {};
    result.promise = new QueuedPromise((resolve, reject) => {
      result.resolve = resolve;
      result.reject = reject;
    });
    return result;
  }

  static all(values) {
    return collect(values, (promise, set, reject) => promise.then(set, reject));
  }

  static allSettled(values) {
    return collect(values, (promise, set) =>
      promise.then(
        value => set({ status: 'fulfilled', value }),
        reason => set({ status: 'rejected', reason }),
      ),
    );
  }

  static race(values) {
    return new QueuedPromise((resolve, reject) => {
      for (const value of values) QueuedPromise.resolve(value).then(resolve, reject);
    });
  }

  static any(values) {
    return new QueuedPromise((resolve, reject) => {
      collect(values, (promise, set) => promise.then(resolve, set)).then(errors => {
        const error = new Error('All promises were rejected');
        error.errors = errors;
        reject(error);
      });
    });
  }
}

function collect(values, subscribe) {
  return new QueuedPromise((resolve, reject) => {
    const promises = Array.from(values, value => QueuedPromise.resolve(value));
    const results = new Array(promises.length);
    let missing = promises.length;
    if (missing === 0) resolve(results);
    promises.forEach((promise, index) => {
      const set = result => {
        results[index] = result;
        missing -= 1;
        if (missing === 0) resolve(results);
      };
      subscribe(promise, set, reject);
    });
  });
}

Object.defineProperty(QueuedPromise, 'name', { value: 'Promise' });
globalThis.Promise = QueuedPromise;
globalThis.queueMicrotask = action => {
  queue.push(action);
};
