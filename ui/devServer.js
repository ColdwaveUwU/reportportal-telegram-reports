/* Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems. */
/* Serves the built page to a running ReportPortal. See "Commands" in CONTRIBUTING.md. */
const { createReadStream, promises } = require('fs');
const { createServer } = require('http');
const path = require('path');

const FOLDER = path.join(__dirname, 'build/public');
const PORT = 9090;
const TYPES = { '.js': 'text/javascript', '.json': 'application/json', '.svg': 'image/svg+xml' };
const HEADERS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': '*',
  'Access-Control-Allow-Headers': '*',
  'Cache-Control': 'no-cache, no-store, must-revalidate, max-age=0',
};

/** Finds a file in the folder. Throws an error if there is no such file or if the path leaves the folder. */
const findFile = async (url) => {
  const file = path.join(FOLDER, decodeURIComponent(url.split('?')[0]));
  const found = file.startsWith(FOLDER + path.sep) && (await promises.stat(file));
  if (!found || !found.isFile()) {
    throw new Error('Not found');
  }
  return { file, size: found.size };
};

createServer(async ({ method, url }, response) => {
  console.log(`${method} ${url}`);
  if (method === 'OPTIONS') {
    response.writeHead(204, HEADERS).end();
    return;
  }
  if (method !== 'GET' && method !== 'HEAD') {
    response.writeHead(405, { ...HEADERS, Allow: 'GET, HEAD, OPTIONS', 'Content-Length': 0 }).end();
    return;
  }
  try {
    const { file, size } = await findFile(url);
    const type = TYPES[path.extname(file)] || 'application/octet-stream';
    response.writeHead(200, { ...HEADERS, 'Content-Type': type, 'Content-Length': size });
    if (method === 'GET') {
      createReadStream(file).on('error', () => response.destroy()).pipe(response);
    } else {
      response.end();
    }
  } catch {
    response.writeHead(404, { ...HEADERS, 'Content-Length': 0 }).end();
  }
}).listen(PORT, 'localhost', () => console.log(`Serving files from ${FOLDER} at http://localhost:${PORT}`));
