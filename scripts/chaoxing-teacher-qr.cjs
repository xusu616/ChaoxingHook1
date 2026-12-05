// Reads only normal responses of the teacher page; no request replay or sign submission.
const fs = require('node:fs');
const path = require('node:path');
const {spawnSync} = require('node:child_process');

const SESSION = 'c420d257-6ced-481a-919f-97de3bfca610';
const REFRESH_PATH = '/v2/apis/sign/refreshQRCode';
const CLI_RELATIVE = 'out/Default/gen/src/bin/chrome-devtools.js';

function isOfficialUrl(raw) {
  const url = new URL(raw);
  return url.protocol === 'https:' && (url.hostname === 'chaoxing.com' || url.hostname.endsWith('.chaoxing.com'));
}

function refreshRequests(requests, activeId) {
  return requests.filter(request => {
    const url = new URL(request.url);
    return isOfficialUrl(request.url) && url.pathname === REFRESH_PATH &&
      request.method === 'GET' && request.status === '200' &&
      (!activeId || url.searchParams.get('activeId') === activeId);
  });
}

function extractSample(request, detail, observedAt) {
  if (detail.requestId !== request.requestId || detail.url !== request.url || detail.status !== '200') {
    throw new Error('请求记录已变化，请重新运行工具。');
  }
  if (typeof detail.responseBody !== 'string') throw new Error('浏览器未保留响应正文，请等待下一次正常刷新。');
  let response;
  try { response = JSON.parse(detail.responseBody); }
  catch { throw new Error('刷新响应不是可读取的 JSON；请确认教师二维码弹窗仍在正常刷新。'); }
  const data = response.data;
  const successful = response.result === true || response.result === 1;
  if (!successful || !data || typeof data.enc !== 'string' || !data.enc ||
      !['string', 'number'].includes(typeof data.signCode)) {
    throw new Error('服务器没有返回成功的二维码刷新数据；请检查教师页面。');
  }
  const url = new URL(request.url);
  return {observedAt, requestId: request.requestId, activeId: url.searchParams.get('activeId'),
    requestTime: url.searchParams.get('time'), enc: data.enc, signCode: String(data.signCode)};
}

function findCli(explicitPath) {
  if (explicitPath) {
    const resolved = path.resolve(explicitPath);
    if (!fs.existsSync(resolved)) throw new Error('指定的 CliPath 不存在。');
    return resolved;
  }
  const roots = [
    path.join(process.env.LOCALAPPDATA || '', 'npm-cache', '_npx'),
    path.resolve(__dirname, '../node_modules/chrome-devtools-mcp'),
    path.join(process.env.APPDATA || '', 'npm/node_modules/chrome-devtools-mcp'),
    path.join(path.dirname(process.execPath), 'node_modules/chrome-devtools-mcp'),
  ];
  const candidates = [];
  for (const root of roots) {
    if (!fs.existsSync(root)) continue;
    const packages = root.endsWith('_npx')
      ? fs.readdirSync(root, {withFileTypes: true}).filter(entry => entry.isDirectory())
        .map(entry => path.join(root, entry.name, 'node_modules/chrome-devtools-mcp'))
      : [root];
    for (const directory of packages) {
      const file = path.join(directory, CLI_RELATIVE);
      const manifest = path.join(directory, 'package.json');
      if (!fs.existsSync(file) || !fs.existsSync(manifest)) continue;
      const version = JSON.parse(fs.readFileSync(manifest, 'utf8')).version;
      if (/^\d+\.\d+\.\d+$/.test(version)) candidates.push({file, version: version.split('.').map(Number)});
    }
  }
  candidates.sort((a, b) => {
    for (let index = 0; index < 3; index++) if (a.version[index] !== b.version[index]) return b.version[index] - a.version[index];
    return 0;
  });
  if (!candidates.length) throw new Error('未找到带 CLI 的 Chrome DevTools 包。先运行 npm install -g chrome-devtools-mcp@1.15.0，或传入 -CliPath。');
  return candidates[0].file;
}

function parseOptions(args) {
  const values = {};
  const switches = new Set(['--list-pages', '--watch', '--every-response', '--stop']);
  const parameters = new Set(['--page-id', '--active-id', '--timeout-seconds', '--output', '--cli-path']);
  for (let index = 0; index < args.length; index++) {
    const key = args[index];
    if (switches.has(key)) values[key] = true;
    else if (parameters.has(key) && args[index + 1] && !args[index + 1].startsWith('--')) values[key] = args[++index];
    else throw new Error(`无法识别的参数 ${key}`);
  }
  const pageId = values['--page-id'] === undefined ? undefined : Number(values['--page-id']);
  const timeoutSeconds = Number(values['--timeout-seconds'] || 30);
  if (pageId !== undefined && (!Number.isSafeInteger(pageId) || pageId < 0)) throw new Error('PageId 必须是非负整数。');
  if (!Number.isSafeInteger(timeoutSeconds) || timeoutSeconds < 1 || timeoutSeconds > 3600) throw new Error('TimeoutSeconds 必须在 1–3600 之间。');
  return {...values, pageId, timeoutSeconds};
}

function makeCli(cliPath) {
  return (command, args = [], json = false) => {
    const result = spawnSync(process.execPath, [cliPath, command, ...args, '--sessionId', SESSION,
      ...(json ? ['--output-format', 'json'] : [])], {encoding: 'utf8', windowsHide: true,
      timeout: 65000, maxBuffer: 32 * 1024 * 1024});
    // Don't echo CLI stdout/stderr: detailed network results can contain cookies or unrelated values.
    if (result.error || result.status !== 0) throw new Error(`Chrome DevTools 的 ${command} 失败。请检查 Chrome 的调试授权、页面是否仍打开，以及 CLI 版本。`);
    if (!json) return result.stdout;
    let value;
    try { value = JSON.parse(result.stdout); }
    catch { throw new Error('CLI 未返回结构化 JSON。请使用带 CLI 的版本，或传入 -CliPath。'); }
    if (!value || Array.isArray(value) || typeof value !== 'object') throw new Error('CLI 的 JSON 格式不兼容。');
    return value;
  };
}

async function main(args) {
  const options = parseOptions(args);
  const cli = makeCli(findCli(options['--cli-path']));
  if (options['--stop']) { cli('stop'); console.error('已停止此工具的独立调试连接。'); return; }
  const status = cli('status');
  if (!status.includes('daemon is running.')) {
    console.error('正在连接现有 Chrome；若浏览器显示调试授权提示，请点击允许。');
    cli('start', ['--autoConnect', '--no-usage-statistics', '--no-performance-crux']);
  }
  const pages = cli('list_pages', [], true).pages || [];
  const officialPages = pages.filter(page => isOfficialUrl(page.url));
  if (options['--list-pages']) {
    for (const page of officialPages) {
      const url = new URL(page.url);
      console.log(`${page.id}\t${url.origin}${url.pathname}`);
    }
    if (!officialPages.length) console.error('未找到学习通网页，请在当前 Chrome 打开教师签到二维码弹窗。');
    return;
  }
  const page = options.pageId === undefined ? officialPages.length === 1 ? officialPages[0] : undefined
    : officialPages.find(item => item.id === options.pageId);
  if (!page) throw new Error('无法唯一选定学习通页面。先用 -ListPages 查看，再用 -PageId 指定教师课程页。');
  const list = () => cli('list_network_requests', [String(page.id), '--resourceTypes', 'xhr', 'fetch'], true).networkRequests || [];
  const initial = list();
  // Require a new request after connecting, so an old history token is never returned as current.
  let lastSeen = initial.reduce((highest, request) => Math.max(highest, request.requestId), -1);
  let lastTokens;
  let waitingSince = Date.now();
  const output = options['--output'] ? path.resolve(options['--output']) : undefined;
  let outputReady = false;
  console.error('等待教师二维码的下一次正常刷新；Ctrl+C 结束观察。');
  while (true) {
    const requests = refreshRequests(list(), options['--active-id']).filter(request => request.requestId > lastSeen);
    const activities = new Set(requests.map(request => new URL(request.url).searchParams.get('activeId')));
    if (activities.size > 1) throw new Error('页面包含多场活动的刷新请求，请用 -ActiveId 明确指定。');
    if (requests.length) {
      const selected = options['--every-response']
        ? requests.sort((a, b) => a.requestId - b.requestId)
        : [requests.reduce((newest, item) => item.requestId > newest.requestId ? item : newest)];
      for (const request of selected) {
        const detail = cli('get_network_request', [String(page.id), '--reqid', String(request.requestId)], true).networkRequest;
        if (!detail) throw new Error('CLI 未返回请求详情。');
        const sample = extractSample(request, detail, new Date().toISOString());
        lastSeen = request.requestId;
        waitingSince = Date.now();
        const tokens = JSON.stringify([sample.activeId, sample.enc, sample.signCode]);
        if (options['--every-response'] || tokens !== lastTokens) {
          const line = JSON.stringify(sample);
          if (output) {
            // New file only; explicit output must never overwrite an existing file.
            if (!outputReady) { fs.writeFileSync(output, line + '\n', {encoding: 'utf8', flag: 'wx'}); outputReady = true; }
            else fs.appendFileSync(output, line + '\n', 'utf8');
          }
          console.log(line);
          lastTokens = tokens;
        }
        if (!options['--watch']) return;
      }
    }
    if (Date.now() - waitingSince >= options.timeoutSeconds * 1000) throw new Error('超时：未收到新的二维码刷新。请保持教师二维码弹窗打开，并核对 PageId/ActiveId。');
    await new Promise(resolve => setTimeout(resolve, 1000));
  }
}

module.exports = {refreshRequests, extractSample, parseOptions};
if (require.main === module) main(process.argv.slice(2)).catch(error => {
  console.error(error.code === 'EEXIST' ? '输出文件已存在，请改用新的 OutputPath。' : error.message);
  process.exitCode = 1;
});
