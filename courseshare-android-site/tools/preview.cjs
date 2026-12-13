const http = require('node:http');
const { createReadStream, statSync } = require('node:fs');
const { resolve, extname, sep } = require('node:path');

const root = resolve(__dirname, '../dist');
const types = { '.html': 'text/html; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.webp': 'image/webp', '.png': 'image/png', '.apk': 'application/vnd.android.package-archive' };

http.createServer((req, res) => {
  const url = new URL(req.url, 'http://localhost');
  if (url.pathname === '/') { res.writeHead(302, { Location: '/android/' }).end(); return; }
  if (!url.pathname.startsWith('/android/')) { res.writeHead(404).end(); return; }
  const path = resolve(root, url.pathname.slice('/android/'.length) || 'index.html');
  if (!path.startsWith(root + sep)) { res.writeHead(404).end(); return; }
  try {
    const file = statSync(path);
    if (!file.isFile()) { res.writeHead(404).end(); return; }
    res.writeHead(200, { 'Content-Type': types[extname(path)] || 'application/octet-stream',
      'Content-Length': file.size });
    if (req.method === 'HEAD') res.end();
    else createReadStream(path).pipe(res);
  } catch { res.writeHead(404).end(); }
}).listen(process.argv[2] || 8873, '127.0.0.1', function () {
  console.log('http://127.0.0.1:' + this.address().port + '/android/');
});
