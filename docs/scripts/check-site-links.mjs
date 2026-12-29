// Validate the rendered VitePress output, including links inside raw HTML and
// Vue-generated image galleries that VitePress's Markdown checker misses.
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { resolve, relative, sep } from 'node:path'

const dist = resolve('.vitepress/dist')
const site = new URL('https://koukomin.github.io/Telos-Launcher/')
const base = site.pathname
const pages = new Map()
const failures = new Map()

function walk(dir) {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const path = resolve(dir, entry.name)
    if (entry.isDirectory()) {
      // Dokka is generated separately; this check covers VitePress pages.
      if (dir === dist && entry.name === 'reference') continue
      walk(path)
    } else if (entry.isFile() && entry.name.endsWith('.html') && entry.name !== '404.html') {
      const html = readFileSync(path, 'utf8')
      const rel = relative(dist, path).split(sep).join('/')
      const route = rel.endsWith('/index.html') || rel === 'index.html'
        ? rel.slice(0, -'index.html'.length)
        : rel.slice(0, -'.html'.length)
      const ids = new Set([...html.matchAll(/\bid="([^"]+)"/g)].map(m => m[1]))
      pages.set(path, { html, route, ids })
    }
  }
}

function fileExists(file) {
  try { return statSync(file).isFile() } catch { return false }
}

function record(source, target, reason) {
  const key = `${reason}: ${target}`
  if (!failures.has(key)) failures.set(key, new Set())
  failures.get(key).add(source || '/')
}

walk(dist)
for (const { html, route } of pages.values()) {
  const from = new URL(route, site)
  // Generated VitePress HTML uses quoted attributes; decode the small set of
  // entities relevant to URL attributes. Skip external URLs and inline data.
  for (const tag of html.matchAll(/<(?:a|img|script|link|source)\b[^>]*>/gi)) {
    const raw = tag[0].match(/\b(?:href|src)="([^"]+)"/i)?.[1]
    if (!raw) continue
    let dest
    try { dest = new URL(raw.replaceAll('&amp;', '&'), from) } catch { continue }
    if (dest.origin !== site.origin) continue
    if (!dest.pathname.startsWith(base)) {
      record(route, dest.pathname, 'wrong Pages base')
      continue
    }
    const pathname = decodeURIComponent(dest.pathname.slice(base.length))
    if (pathname.startsWith('reference/')) continue
    const path = resolve(dist, pathname)
    if (path !== dist && !path.startsWith(dist + sep)) {
      record(route, dest.pathname, 'outside output')
      continue
    }
    const candidates = dest.pathname.endsWith('/')
      ? [resolve(path, 'index.html')]
      : [path, path + '.html', resolve(path, 'index.html')]
    const target = candidates.find(fileExists)
    if (!target) {
      record(route, dest.pathname, 'missing file')
      continue
    }
    const page = pages.get(target)
    if (dest.hash && page && !page.ids.has(decodeURIComponent(dest.hash.slice(1)))) {
      record(route, dest.pathname + dest.hash, 'missing heading')
    }
  }
}

if (failures.size) {
  for (const [failure, sources] of failures) {
    console.error(`${failure} (from ${[...sources].slice(0, 3).join(', ')}; ${sources.size} page(s))`)
  }
  process.exitCode = 1
} else {
  console.log(`Rendered link check passed for ${pages.size} VitePress HTML pages.`)
}
