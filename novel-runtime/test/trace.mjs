// node test/trace.mjs <plugin.js> <method> <args as json>: shows the answer, the requests and what was logged
import { readFileSync } from 'node:fs';
import { Engine, respondOverNetwork } from './engine.mjs';

const [file, method, args] = process.argv.slice(2);
const engine = new Engine({
  respond: request => {
    const response = respondOverNetwork(request);
    const type = response.headers.find(([name]) => /^content-type$/i.test(name));
    console.log(`${request.method} ${request.url} -> ${response.status} ${type ? type[1] : ''} ${response.body.length} bytes`);
    return response;
  },
});
engine.load(readFileSync(file, 'utf8'));
try {
  console.log(JSON.stringify(engine.call(method, JSON.parse(args)), null, 1).slice(0, 1500));
} catch (error) {
  console.log(`FAILED ${error.message}`);
}
engine.log.forEach(line => console.log(`log: ${line}`.slice(0, 300)));
engine.close();
