// Run from the repository root: node scripts/check-teacher-qr-observer.cjs
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const kotlin = fs.readFileSync('app/src/main/java/com/fredoseep/chaoxinghook/function/TeacherQrDiagnostics.kt', 'utf8');
const script = kotlin.split('private val SCRIPT = """')[1].split('""".trimIndent()')[0];
const epoch = 1700000000000;
const qrPath = '/v2/apis/sign/refreshQRCode';

function fixture(isTeacher, deferFetch = false) {
  let now = 0;
  const reports = [], calls = [], events = new Map();
  class Xhr {
    constructor() { this.listeners = new Set(); this.responseType = ''; }
    open(...args) { calls.push(args); return 'original-open-return'; }
    addEventListener(event, callback) { assert.equal(event, 'load'); this.listeners.add(callback); }
    removeEventListener(event, callback) { this.listeners.delete(callback); }
    load() { const callbacks = [...this.listeners]; this.listeners.clear(); callbacks.forEach(callback => callback.call(this)); }
  }
  const responseText = JSON.stringify({data: {enc: 'PRIVATE_TOKEN_EXAMPLE', time: 123, name: 'PRIVATE_ACCOUNT_EXAMPLE'}});
  let clones = 0, resolveFetch;
  const response = {clone: () => { clones++; return {text: () => Promise.resolve(responseText)}; }};
  const pending = deferFetch ? new Promise(resolve => { resolveFetch = resolve; }) : Promise.resolve(response);
  const originalFetch = (...args) => { calls.push(args); return pending; };
  const originalOpen = Xhr.prototype.open;
  class Request { constructor(url) { this.url = url; } }
  const window = {fetch: originalFetch, addEventListener: (name, callback) => events.set(name, callback),
    removeEventListener: (name, callback) => { if (events.get(name) === callback) events.delete(name); },
    __cxTeacherQrDiagnostics: {publish: (generation, stage, raw) => reports.push({generation, stage, ...JSON.parse(raw)})}};
  const context = {window, XMLHttpRequest: Xhr, Request, URL, performance: {now: () => now}, Date: {now: () => epoch + now},
    location: {href: 'https://mobilelearn.chaoxing.com/teacher/qr'},
    document: {body: {innerText: isTeacher ? '二维码签到 签到率' : '课程内容'},
      scripts: [{src: '', textContent: 'setInterval(refreshQRCode, 10000); Date.now(); new Date().getTime(); data.enc; data.signCode;'}]}};
  const reinject = generation => vm.runInNewContext(script.replace('__CX_QR_GENERATION__', String(generation)), context);
  reinject(0);
  return {Xhr, Request, window, reports, calls, events, originalFetch, originalOpen, pending, responseText,
    reinject, resolveFetch: () => resolveFetch(response), getClones: () => clones, setTime: value => { now = value; }};
}

function beginQr(fixture, at, activity = 'PRIVATE_ACTIVITY_1') {
  fixture.setTime(at);
  const xhr = new fixture.Xhr();
  xhr.open('GET', qrPath + '?activeId=' + activity + '&time=' + (epoch + at), true);
  return xhr;
}

function finishQr(fixture, xhr, token, code) {
  xhr.responseText = JSON.stringify({result: true, data: {enc: token, signCode: code}});
  xhr.load();
  return fixture.reports.at(-1);
}

(async function () {
  const normal = fixture(false);
  assert.equal(normal.window.fetch, normal.originalFetch);
  assert.equal(normal.Xhr.prototype.open, normal.originalOpen);
  assert.equal(normal.reports.length, 0);

  const teacher = fixture(true);
  assert.equal(teacher.reports[0].usesDateNow, true);
  assert.equal(teacher.reports[0].usesGetTime, true);
  assert.equal(teacher.reports[0].referencesEnc, true);
  assert.equal(teacher.reports[0].referencesRefreshQRCode, true);
  assert.deepEqual(teacher.reports[0].literalTimerMilliseconds, [10000]);
  const xhr = new teacher.Xhr();
  const argumentsA = ['GET', '/sign/refresh?id=PRIVATE_ID&timestamp=123', true];
  assert.equal(xhr.open(...argumentsA), 'original-open-return');
  assert.deepEqual(teacher.calls[0], argumentsA);
  teacher.setTime(10000);
  xhr.open('GET', '/sign/refresh?id=PRIVATE_ID&timestamp=456', true);
  xhr.responseText = teacher.responseText;
  xhr.load();
  const refresh = teacher.reports.filter(report => report.stage === 'refresh');
  assert.equal(refresh.length, 1, 'a reused XHR must publish only its current response');
  assert.equal(refresh[0].requestIntervalMilliseconds, 10000);
  assert.deepEqual(refresh[0].responseFields, ['data', 'enc', 'time']);

  const tokenA = 'a'.repeat(32), tokenB = 'b'.repeat(32), tokenC = 'c'.repeat(32);
  const codeA = 'PRIVATE_CODE_A', codeB = 'PRIVATE_CODE_B', codeC = 'PRIVATE_CODE_C';
  let row = finishQr(teacher, beginQr(teacher, 0), tokenA, codeA);
  assert.equal(row.requestTimeDigits, 13);
  assert.equal(row.timeNearClientMilliseconds, true);
  assert.equal(row.timeNearClientSeconds, false);
  row = finishQr(teacher, beginQr(teacher, 1000), tokenA, codeA);
  assert.equal(row.requestTimeStep, 1000);
  assert.equal(row.encChanged, false);
  assert.equal(row.tokensChangedTogether, false);
  row = finishQr(teacher, beginQr(teacher, 10000), tokenB, codeB);
  assert.equal(row.encChangeCount, 1);
  assert.equal(row.encChangeIntervalMilliseconds, undefined, 'the first transition has only a lower bound');
  assert.equal(row.tokensChangedTogether, true);
  row = finishQr(teacher, beginQr(teacher, 20000), tokenC, codeC);
  assert.equal(row.encChangeIntervalMilliseconds, 10000);
  assert.equal(row.signCodeChangeIntervalMilliseconds, 10000);
  row = finishQr(teacher, beginQr(teacher, 21000), tokenC, codeC);
  assert.equal(row.encChangeIntervalMilliseconds, 10000, 'keep the measured interval in later reports');
  row = finishQr(teacher, beginQr(teacher, 22000, 'PRIVATE_ACTIVITY_2'), tokenA, codeA);
  assert.equal(row.encChangeCount, 0, 'different activities need independent token history');
  assert.equal(row.requestTimeStep, undefined);

  const ordered = fixture(true);
  finishQr(ordered, beginQr(ordered, 0), tokenA, codeA);
  const delayed = beginQr(ordered, 10000);
  finishQr(ordered, beginQr(ordered, 20000), tokenB, codeB);
  finishQr(ordered, delayed, tokenA, codeA);
  row = finishQr(ordered, beginQr(ordered, 30000), tokenC, codeC);
  assert.equal(row.encChangeCount, 2, 'a late response must not add a spurious transition');
  assert.equal(row.encChangeIntervalMilliseconds, 10000);

  const input = new teacher.Request('https://mobilelearn.chaoxing.com/sign/refresh?enc=PRIVATE_TOKEN_EXAMPLE');
  assert.equal(teacher.window.fetch(input), teacher.pending, 'fetch must return the original promise');
  await new Promise(resolve => setImmediate(resolve));
  const serialized = JSON.stringify(teacher.reports);
  for (const secret of ['PRIVATE_TOKEN_EXAMPLE', 'PRIVATE_ACCOUNT_EXAMPLE', 'PRIVATE_ID',
    'PRIVATE_ACTIVITY_1', 'PRIVATE_ACTIVITY_2', tokenA, tokenB, tokenC, codeA, codeB, codeC, String(epoch)]) {
    assert.equal(serialized.includes(secret), false, 'diagnostics must exclude token, account and absolute time values');
  }
  const unfinished = beginQr(teacher, 31000);
  teacher.events.get('pagehide')();
  assert.equal(teacher.window.fetch, teacher.originalFetch);
  assert.equal(teacher.Xhr.prototype.open, teacher.originalOpen);
  const reportCount = teacher.reports.length;
  finishQr(teacher, unfinished, tokenA, codeA);
  assert.equal(teacher.reports.length, reportCount, 'responses after page exit must not publish stale diagnostics');

  const toggled = fixture(true, true);
  const oldXhr = beginQr(toggled, 0);
  toggled.window.fetch('/v2/apis/sign/refreshQRCode');
  const oldOpen = toggled.Xhr.prototype.open, oldFetch = toggled.window.fetch;
  toggled.window.__cxTeacherQrCleanup();
  assert.equal(toggled.Xhr.prototype.open, toggled.originalOpen);
  assert.equal(toggled.window.fetch, toggled.originalFetch);
  assert.equal(toggled.events.has('pagehide'), false);
  const stoppedCount = toggled.reports.length;
  // 即使页面其他代码保留了旧 wrapper，停用后也只能走原函数。
  const inactiveXhr = new toggled.Xhr();
  oldOpen.call(inactiveXhr, 'GET', qrPath);
  assert.equal(inactiveXhr.listeners.size, 0);
  assert.equal(oldFetch(qrPath), toggled.pending);
  toggled.reinject(2);
  const restartedCount = toggled.reports.length;
  assert.equal(toggled.reports.at(-1).generation, '2');
  const currentOpen = toggled.Xhr.prototype.open;
  toggled.reinject(2);
  assert.equal(toggled.Xhr.prototype.open, currentOpen, 'same generation must not install twice');
  assert.equal(toggled.reports.length, restartedCount);
  // 关掉再开启后，先前的异步请求也不能污染新的观察。
  finishQr(toggled, oldXhr, tokenA, codeA);
  toggled.resolveFetch();
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(toggled.getClones(), 0, 'disabled pending fetch must not read the response');
  assert.equal(toggled.reports.length, restartedCount);
  assert.equal(restartedCount, stoppedCount + 1);
  finishQr(toggled, beginQr(toggled, 10000), tokenB, codeB);
  assert.equal(toggled.reports.at(-1).encChangeCount, 0, 're-enable must start a fresh history');
  const laterOpen = function (...args) { return currentOpen.apply(this, args); };
  const laterFetch = (...args) => toggled.originalFetch(...args);
  toggled.Xhr.prototype.open = laterOpen;
  toggled.window.fetch = laterFetch;
  toggled.window.__cxTeacherQrCleanup();
  assert.equal(toggled.Xhr.prototype.open, laterOpen, 'cleanup must preserve later page wrappers');
  assert.equal(toggled.window.fetch, laterFetch);
  console.log('Passed: source detection, request preservation, XHR reuse, time deltas, token rotation, activity isolation, response ordering, redaction, page cleanup, disable/re-enable and pending callback isolation.');
})().catch(error => { console.error(error); process.exitCode = 1; });
