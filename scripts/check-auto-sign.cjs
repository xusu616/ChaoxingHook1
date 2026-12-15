// Run from the repository root: node scripts/check-auto-sign.cjs
// Exercise the injected source without Android, network requests or device data.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const root = 'app/src/main/java/com/fredoseep/chaoxinghook/function/';
const java = fs.readFileSync(root + 'AutoSignHook.java', 'utf8');
const rules = fs.readFileSync(root + 'SignCodeRules.kt', 'utf8');
function script(gestureOn = true, codeOn = true) {
  const values = {gestureOn, codeOn, cfgLat: '', cfgLon: ''};
  for (const [, name, literal] of rules.matchAll(/const val (\w+) = ("(?:\\.|[^"\\])*")/g)) {
    values['SignCodeRules.' + name] = JSON.parse(literal);
  }
  const body = java.split('static String buildAutoCodeSignJs(')[1].split('\n    }')[0];
  return body.split(/\r?\n/).filter(line => /^\s*(return "|\+ ")/.test(line)).map(line => {
    const tokens = line.match(/"(?:\\.|[^"\\])*"|[A-Za-z_][\w.]*/g);
    return tokens.filter(token => token !== 'return').map(token => {
      if (token.startsWith('"')) return JSON.parse(token);
      assert(Object.hasOwn(values, token), 'unknown Java expression: ' + token);
      return String(values[token]);
    }).join('');
  }).join('');
}

class Events {
  constructor() { this.listeners = new Map(); }
  addEventListener(name, handler) {
    if (!this.listeners.has(name)) this.listeners.set(name, new Set());
    this.listeners.get(name).add(handler);
  }
  removeEventListener(name, handler) { this.listeners.get(name)?.delete(handler); }
  emit(name, trusted = true) {
    for (const handler of [...(this.listeners.get(name) || [])]) handler({isTrusted: trusted});
  }
}

function fixture(mode = 'gesture', digits = 4) {
  const reports = [], requests = [], timers = [], triggers = [], locationCalls = [];
  const settings = {gesture: true, code: true};
  class Input extends Events {
    constructor(id, index) { super(); this.id = id; this.index = index; this._value = ''; this.isConnected = true; this.events = []; }
    get value() { return this._value; }
    set value(value) { this._value = String(value); }
    getAttribute(name) { return name === 'codeIndex' ? String(this.index) : name === 'value' ? this.value : null; }
    focus() {}
    dispatchEvent(event) { this.events.push(event.type); document.emit(event.type, false); }
  }
  const elements = {};
  let codeInputs = [];
  function showInputs() {
    if (mode === 'gesture') {
      elements.gesturepwd = new Input('gesturepwd');
      elements.code = new Input('code');
    } else {
      codeInputs = Array.from({length: digits}, (_, i) => new Input('digit' + i, i + 1));
      elements.mobileInput = new Input('mobileInput');
    }
  }
  const frames = [];
  const document = Object.assign(new Events(), {
    getElementById(id) { return elements[id] || null; },
    querySelectorAll(selector) {
      if (selector === 'iframe') return frames;
      if (selector === 'input[codeIndex]') return codeInputs;
      if (selector === 'input') return [...Object.values(elements), ...codeInputs];
      return [];
    }
  });
  class Xhr {
    constructor() { requests.push(this); }
    open(method, url) { this.method = method; this.url = url; }
    send() {}
    respond(status = 200, text = '<input id="code" value="1234">') {
      this.status = status; this.readyState = 4; this.responseText = text; this.onreadystatechange();
    }
  }
  function jquery(target) {
    return {trigger(name, args) { triggers.push({target, name, args}); return this; }};
  }
  jquery.fn = {};
  const window = Object.assign(new Events(), {
    document, location: {href: 'https://mobilelearn.chaoxing.com/newsign/sign?activeId=101', search: '?activeId=101'},
    jQuery: jquery, XMLHttpRequest: Xhr, HTMLInputElement: Input,
    Event: class { constructor(type) { this.type = type; } },
    __cxSignDiagnostics: {
      isEnabled(kind) { return settings[kind]; },
      report(step, kind) { reports.push({step, kind}); }, structure() {}
    },
    jsBridge: {trigger(name, data) { locationCalls.push({name, data}); }}
  });
  document.defaultView = window;
  document.location = window.location;
  const context = vm.createContext({window, document, URL, URLSearchParams,
    DOMParser: class {
      parseFromString(text) {
        const value = /value="([^"]*)"/.exec(text)?.[1];
        return {getElementById(id) { return id === 'code' && value !== undefined ? {value, getAttribute() { return value; }} : null; },
          querySelectorAll() { return []; }};
      }
    }, setTimeout(callback, delay) { timers.push({callback, delay}); }});
  showInputs();
  return {window, document, elements, settings, frames, reports, requests, triggers, locationCalls,
    get codeInputs() { return codeInputs; },
    run(g = true, c = true) { return vm.runInContext(script(g, c), context); },
    tick() { assert(timers.length, 'expected a pending timer'); timers.shift().callback(); },
    drain() { let count = 0; while (timers.length) { assert(++count < 100); this.tick(); } },
    hideInputs() { for (const e of [...Object.values(elements), ...codeInputs]) e.isConnected = false; for (const key of Object.keys(elements)) delete elements[key]; codeInputs = []; },
    showInputs, DOMParser: context.DOMParser, has(step) { return reports.some(report => report.step === step); }};
}

let checks = 0;
function test(name, run) { run(); checks++; console.log('PASS ' + name); }

test('normal gesture uses original event and deduplicates repeated callbacks', () => {
  const f = fixture();
  assert.equal(f.run(), 'armed');
  assert.equal(f.run(), 'already');
  f.requests[0].respond();
  assert.equal(f.elements.code.value, '1234');
  assert.equal(f.triggers.filter(t => t.name === 'hasPasswd').length, 1);
  assert.equal(f.run(), 'already');
  assert.equal(f.requests.length, 1);
  f.window.emit('pagehide');
  assert(!f.has('cancelled'), 'normal result-page navigation must not be reported as a cancelled submission');
});
test('a missing gesture hidden field remains supported', () => {
  const f = fixture(); delete f.elements.code;
  f.run(); f.requests[0].respond();
  assert(f.has('triggered'));
});
for (const code of ['0012', '012345', '01234567']) {
  test('normal numeric code preserves leading zeros: ' + code.length + ' digits', () => {
    const f = fixture('code', code.length);
    f.run(); f.requests[0].respond(200, '<input id="code" value="' + code + '">'); f.drain();
    assert.equal(f.codeInputs.map(e => e.value).join(''), code);
    assert.equal(f.elements.mobileInput.value, code);
    assert(f.has('filled'));
    assert(f.codeInputs.every(e => !e.events.includes('keydown')));
    assert.equal(f.run(), 'already');
  });
}
test('HTTP failure allows a later page callback to try again', () => {
  const f = fixture(); f.run(); f.requests[0].respond(500);
  assert.equal(f.run(), 'armed'); assert.equal(f.requests.length, 2);
});
test('missing code and unsupported lengths release the in-flight marker', () => {
  for (const mode of ['gesture', 'code']) {
    const f = fixture(mode); f.run(); f.requests[0].respond(200, '<html>login</html>');
    assert.equal(f.run(), 'armed');
  }
  const f = fixture('code', 6); f.run(); f.requests[0].respond();
  assert(f.has('unsupported-code-length')); assert.equal(f.run(), 'armed');
});
test('late inputs can be detected after the previous detection window expired', () => {
  const f = fixture(); f.hideInputs(); f.run(); f.drain();
  assert(f.has('not-found')); f.showInputs(); assert.equal(f.run(), 'armed');
});
test('enabling the matching mode restarts detection without a reload', () => {
  const f = fixture(); f.run(false, true);
  assert.equal(f.requests.length, 0); assert.equal(f.run(true, true), 'armed');
  f.drain(); assert.equal(f.requests.length, 1);
});
test('current form activity wins over an unrelated iframe activity', () => {
  const f = fixture(); f.window.location.search = ''; f.elements.activeId = {value: '101'};
  f.frames.push({contentDocument: {getElementById() { return null; }, querySelectorAll() { return []; }},
    contentWindow: {location: {search: '?activeId=202'}}});
  f.run(); assert.match(f.requests[0].url, /activeId=101/);
});
test('missing current activity never borrows an iframe activity', () => {
  const f = fixture(); f.window.location.search = '';
  f.frames.push({contentDocument: null, contentWindow: {location: {search: '?activeId=202'}}});
  f.run(); f.drain(); assert.equal(f.requests.length, 0); assert(f.has('no-aid'));
});
for (const action of ['activity', 'form-activity', 'pagehide', 'input', 'click', 'submit', 'switch', 'replacement', 'hidden-value']) {
  test('stale gesture response is cancelled after ' + action, () => {
    const f = fixture(); f.run();
    if (action === 'activity') f.window.location.search = '?activeId=202';
    if (action === 'form-activity') f.elements.activeId = {value: '202'};
    if (action === 'pagehide') f.window.emit('pagehide');
    if (['input', 'click', 'submit'].includes(action)) f.document.emit(action);
    if (action === 'switch') f.settings.gesture = false;
    if (action === 'replacement') { f.hideInputs(); f.showInputs(); }
    if (action === 'hidden-value') f.elements.code.value = '9876';
    f.requests[0].respond();
    assert.equal(f.triggers.length, 0); assert(f.has('cancelled'));
  });
}
test('a new activity can run while the old response remains harmless', () => {
  const f = fixture(); f.run(); f.window.location.search = '?activeId=202';
  assert.equal(f.run(), 'armed'); f.requests[0].respond();
  assert.equal(f.triggers.length, 0); f.requests[1].respond();
  assert.equal(f.triggers.filter(t => t.name === 'hasPasswd').length, 1);
});
test('existing manual numeric input is preserved', () => {
  const f = fixture('code'); f.codeInputs[0].value = '9';
  assert.equal(f.run(), 'manual-input'); assert.equal(f.requests.length, 0);
});
for (const action of ['input', 'switch', 'value']) {
  test('numeric timer stops after ' + action, () => {
    const f = fixture('code'); f.run(); f.requests[0].respond();
    assert.equal(f.codeInputs[0].value, '1');
    if (action === 'input') f.document.emit('input');
    if (action === 'switch') f.settings.code = false;
    if (action === 'value') f.codeInputs[1].value = '9';
    f.drain(); assert.equal(f.codeInputs[2].value, ''); assert(!f.has('filled')); assert(f.has('cancelled'));
  });
}
for (const action of ['normal', 'removed', 'cross-origin']) {
test('iframe response after ' + action, () => {
  const f = fixture();
  const outer = Object.assign(new Events(), {querySelectorAll(selector) { return selector === 'iframe' ? [frame] : []; }, getElementById() { return null; }});
  const frame = {contentDocument: f.document, contentWindow: f.window, isConnected: true};
  f.window.frameElement = frame;
  const parent = Object.assign(new Events(), {document: outer, __cxSignDiagnostics: f.window.__cxSignDiagnostics});
  outer.defaultView = parent;
  const context = vm.createContext({window: parent, document: outer, URL, URLSearchParams, DOMParser: f.DOMParser, setTimeout() {}});
  assert.equal(vm.runInContext(script(), context), 'armed');
  if (action === 'removed') frame.isConnected = false;
  if (action === 'cross-origin') Object.defineProperty(f.window, 'document', {get() { const error = new Error(); error.name = 'SecurityError'; throw error; }});
  f.requests[0].respond();
  if (action === 'normal') assert(f.has('triggered'));
  else { assert.equal(f.triggers.length, 0); assert(f.has('cancelled')); }
});
}
test('normal location flow still pushes its callback', () => {
  const f = fixture(); f.elements.ifopenAddress = {value: '1'};
  f.run(); f.requests[0].respond();
  f.requests[1].respond(200, JSON.stringify({data: {locationLatitude: 30, locationLongitude: 120}}));
  f.drain(); assert.equal(f.locationCalls.length, 1); assert(f.has('loc-pushed'));
});
test('location timer cannot run after the switch is disabled', () => {
  const f = fixture(); f.elements.ifopenAddress = {value: '1'};
  f.run(); f.requests[0].respond();
  f.requests[1].respond(200, JSON.stringify({data: {locationLatitude: 30, locationLongitude: 120}}));
  f.settings.gesture = false; f.drain(); assert.equal(f.locationCalls.length, 0);
});
test('all emitted stages are accepted by the Kotlin report whitelist', () => {
  const bridge = fs.readFileSync(root + 'SignPageBridge.kt', 'utf8');
  const whitelist = bridge.split('if (step !in setOf(')[1].split(')) return')[0];
  const stages = [...script().matchAll(/step:'([^']+)'/g)].map(m => m[1]);
  stages.push('cancelled', 'http-failed', 'bad-code', 'no-jquery', 'unsupported-code-length', 'not-found');
  for (const stage of new Set(stages)) assert(whitelist.includes('"' + stage + '"'), stage);
});
console.log(checks + ' auto-sign regression checks passed.');
