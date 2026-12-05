const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {spawnSync} = require('node:child_process');
const {refreshRequests, extractSample, parseOptions} = require('./chaoxing-teacher-qr.cjs');

const url = 'https://mobilelearn.chaoxing.com/v2/apis/sign/refreshQRCode?activeId=42&time=123';
const request = {requestId: 7, url, method: 'GET', status: '200'};
assert.deepEqual(refreshRequests([request], '42'), [request]);
assert.deepEqual(refreshRequests([request], '99'), []);
assert.deepEqual(refreshRequests([{...request, status: 'pending'}, {...request, status: '403'},
  {...request, url: url.replace('mobilelearn.chaoxing.com', 'chaoxing.com.example.net')},
  {...request, url: url.replace('refreshQRCode', 'other')}]), []);
const detail = {...request, requestHeaders: {cookie: 'PRIVATE_COOKIE'},
  responseBody: JSON.stringify({result: 1, data: {enc: 'PRIVATE_ENC', signCode: '001234', account: 'PRIVATE_ACCOUNT'}})};
const sample = extractSample(request, detail, 'OBSERVED_TIME');
assert.deepEqual(sample, {observedAt: 'OBSERVED_TIME', requestId: 7, activeId: '42', requestTime: '123', enc: 'PRIVATE_ENC', signCode: '001234'});
assert.equal(JSON.stringify(sample).includes('PRIVATE_COOKIE'), false);
assert.equal(JSON.stringify(sample).includes('PRIVATE_ACCOUNT'), false);
assert.deepEqual(extractSample(request, {...detail, responseBody: JSON.stringify({result: true,
  data: {enc: 'PRIVATE_ENC', signCode: '001234'}})}, 'OBSERVED_TIME'), sample);
assert.throws(() => extractSample(request, {...detail, requestId: 8}, 'NOW'));
assert.throws(() => extractSample(request, {...detail, responseBody: '<html>login</html>'}, 'NOW'));
assert.throws(() => extractSample(request, {...detail, responseBody: JSON.stringify({result: false, data: {enc: 'x', signCode: '1'}})}, 'NOW'));
for (const result of [0, 2, '1', 'true']) {
  assert.throws(() => extractSample(request, {...detail,
    responseBody: JSON.stringify({result, data: {enc: 'x', signCode: '1'}})}, 'NOW'));
}
assert.throws(() => parseOptions(['--page-id', '1.2']));
assert.throws(() => parseOptions(['--timeout-seconds', '0']));
assert.equal(parseOptions(['--watch', '--page-id', '2']).pageId, 2);
assert.equal(parseOptions(['--watch', '--every-response'])['--every-response'], true);

const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'teacher-qr-cli-test-'));
try {
  const fixture = path.join(directory, 'fixture.cjs');
  const counter = path.join(directory, 'counter.txt');
  const output = path.join(directory, 'output.jsonl');
  fs.writeFileSync(fixture, `
    const fs = require('node:fs');
    const command = process.argv[2];
    const request = ${JSON.stringify(request)};
    const detail = ${JSON.stringify(detail)};
    console.error('PRIVATE_CLI_HEADERS');
    if (command === 'status') console.log('chrome-devtools-mcp daemon is running.');
    else if (command === 'list_pages') console.log(JSON.stringify({pages: [{id: 1, url: request.url}]}));
    else if (command === 'list_network_requests') {
      const count = fs.existsSync(${JSON.stringify(counter)}) ? Number(fs.readFileSync(${JSON.stringify(counter)}, 'utf8')) : 0;
      fs.writeFileSync(${JSON.stringify(counter)}, String(count + 1));
      console.log(JSON.stringify({networkRequests: [{...request, requestId: count === 0 ? 7 : 8}]}));
    } else if (command === 'get_network_request') console.log(JSON.stringify({networkRequest: {...detail, requestId: 8}}));
    else process.exit(1);
  `);
  const args = [path.join(__dirname, 'chaoxing-teacher-qr.cjs'), '--cli-path', fixture, '--output', output];
  const run = spawnSync(process.execPath, args, {encoding: 'utf8', timeout: 10000});
  assert.equal(run.status, 0, run.stderr);
  assert.equal(JSON.parse(run.stdout).requestId, 8, 'must ignore the initial historical response');
  assert.equal(run.stdout.includes('PRIVATE_COOKIE'), false);
  assert.equal(run.stderr.includes('PRIVATE_CLI_HEADERS'), false);
  assert.equal(fs.readFileSync(output, 'utf8'), run.stdout);
  const originalFile = fs.readFileSync(output, 'utf8');
  fs.writeFileSync(counter, '0');
  const rerun = spawnSync(process.execPath, args, {encoding: 'utf8', timeout: 10000});
  assert.equal(rerun.status, 1);
  assert.equal(fs.readFileSync(output, 'utf8'), originalFile, 'existing output must be preserved');

  const watchFixture = path.join(directory, 'watch-fixture.cjs');
  fs.writeFileSync(watchFixture, `
    const fs = require('node:fs');
    const command = process.argv[2];
    const request = ${JSON.stringify(request)};
    const detail = ${JSON.stringify(detail)};
    function sample(id) { return {...request, requestId: id, url: request.url.replace('time=123', 'time=' + (id * 1000))}; }
    if (command === 'status') console.log('chrome-devtools-mcp daemon is running.');
    else if (command === 'list_pages') console.log(JSON.stringify({pages: [{id: 1, url: request.url}]}));
    else if (command === 'list_network_requests') {
      const count = Number(fs.readFileSync(${JSON.stringify(counter)}, 'utf8'));
      fs.writeFileSync(${JSON.stringify(counter)}, String(count + 1));
      // End the finite fixture after two polling passes.
      if (count === 3) process.exit(1);
      const requests = count === 0 ? [sample(7)] : count === 1 ? [sample(9), sample(8)] : [sample(9), sample(10)];
      console.log(JSON.stringify({networkRequests: requests}));
    } else if (command === 'get_network_request') {
      const id = Number(process.argv[process.argv.indexOf('--reqid') + 1]);
      console.log(JSON.stringify({networkRequest: {...detail, ...sample(id)}}));
    } else process.exit(1);
  `);
  const watchArgs = [path.join(__dirname, 'chaoxing-teacher-qr.cjs'), '--cli-path', watchFixture, '--watch'];
  fs.writeFileSync(counter, '0');
  const changesOnly = spawnSync(process.execPath, watchArgs, {encoding: 'utf8', timeout: 10000});
  assert.equal(changesOnly.status, 1, 'finite fixture ends by disconnecting');
  assert.deepEqual(changesOnly.stdout.trim().split(/\r?\n/).map(line => JSON.parse(line).requestId), [9]);
  fs.writeFileSync(counter, '0');
  const everyOutput = path.join(directory, 'every-response.jsonl');
  const everyResponse = spawnSync(process.execPath, [...watchArgs, '--every-response', '--output', everyOutput],
    {encoding: 'utf8', timeout: 10000});
  assert.equal(everyResponse.status, 1, 'finite fixture ends by disconnecting');
  const samples = everyResponse.stdout.trim().split(/\r?\n/).map(line => JSON.parse(line));
  assert.deepEqual(samples.map(row => row.requestId), [8, 9, 10], 'all fresh responses must appear in order, without reprinting request 9');
  assert.equal(new Set(samples.map(row => row.enc)).size, 1, 'unchanged tokens still produce fresh samples');
  assert.equal(fs.readFileSync(everyOutput, 'utf8'), everyResponse.stdout);
} finally {
  // Remove only this test's newly created temporary directory.
  fs.rmSync(directory, {recursive: true});
}
console.log('Passed: endpoint filtering, activity selection, success validation, leading zeros, field isolation, CLI integration, fresh responses, output preservation, change-only watch and every-response ordering.');
