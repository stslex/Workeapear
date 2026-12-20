import { execFileSync } from 'node:child_process'
import { existsSync, readFileSync, readdirSync, realpathSync, statSync } from 'node:fs'
import { basename, join, relative, resolve, sep } from 'node:path'
import { pathToFileURL } from 'node:url'

const matches = (text, pattern) => [...text.matchAll(pattern)].map(match => match[1])
const read = file => readFileSync(file, 'utf8')
const cli = (...args) => JSON.parse(execFileSync('openspec', [...args, '--json'], { encoding: 'utf8' }))

function compare(label, indexed, expected) {
  const found = new Set(indexed)
  const missing = [...expected].filter(key => !found.has(key))
  const extra = [...found].filter(key => !expected.has(key))
  if (!expected.size || indexed.length !== found.size || missing.length || extra.length) {
    throw Error(`${label} inventory mismatch: ${indexed.length} rows, ${found.size} distinct, ${expected.size} expected. Missing ${missing}, extra ${extra}`)
  }
}

function requireContent(file) {
  const content = read(file)
  if (!content.trim()) throw Error(`Empty archive artifact: ${file}`)
  return content
}

export function checkArchives(root, index, capabilities, archives) {
  const captured = new Set()
  const baselines = new Set()
  for (const { name, totalTasks, completedTasks } of archives) {
    const dir = join(root, 'openspec/changes/archive', name)
    const proposal = requireContent(join(dir, 'proposal.md'))
    for (const file of ['.openspec.yaml', 'tasks.md']) requireContent(join(dir, file))
    if (!totalTasks || totalTasks !== completedTasks) throw Error(`Incomplete tasks in ${name}`)
    const specs = join(dir, 'specs')
    const ids = new Set()
    if (existsSync(specs)) {
      for (const file of readdirSync(specs, { recursive: true })) {
        if (!file.endsWith('/spec.md')) continue
        requireContent(join(specs, file))
        const id = file.slice(0, -'/spec.md'.length)
        captured.add(id)
        ids.add(id)
      }
    }
    if (!/^\d{4}-\d\d-\d\d-baseline-.+/.test(name)) continue
    baselines.add(name)
    requireContent(join(dir, 'design.md'))
    compare(name, matches(proposal, /^- `([^`]+)`:/gm), ids)
  }
  const missing = [...capabilities].filter(id => !captured.has(id))
  if (missing.length) throw Error(`Capabilities without archived specs: ${missing}`)
  compare('Baseline', matches(index, /\]\(changes\/archive\/([^/]+-baseline-[^/]+)\/design\.md\)/g), baselines)
}

export function checkCapabilities(index, capabilities) {
  compare('Capability', matches(index, /\]\(specs\/([^()\s]+)\/spec\.md\)/g), capabilities)
}

function ownershipRows(index, heading, capabilities) {
  const sections = index.split(/^[ \t]*##[ \t]+/m).filter(text => text.split('\n', 1)[0].trim() === heading)
  if (!sections.length) throw Error(`Missing section: ${heading}`)
  if (sections.length > 1) throw Error(`Duplicate section: ${heading}`)
  const [header, divider, ...rows] = sections[0].split('\n').map(line => line.trim()).filter(line => line.startsWith('|'))
  if (!/^\|[^|`]+\|[^|`]+\|$/.test(header) || !/^\|\s*-{3,}\s*\|\s*-{3,}\s*\|$/.test(divider)) {
    throw Error(`Invalid table: ${heading}`)
  }
  return rows.map(line => {
    const match = /^\|\s*([^|]+?)\s*\|\s*([^|]*)\|$/.exec(line)
    if (!match) throw Error(`Invalid ${heading} row: ${line}`)
    const [, owner, contracts] = match
    const ids = contracts.split(',').map(cell => /^`([^`]+)`$/.exec(cell.trim())?.[1])
    if (ids.some(id => !capabilities.has(id))) throw Error(`Invalid contract IDs for ${owner}: ${contracts}`)
    return owner
  })
}

function graphName(route) {
  const aliases = {
    Training: 'singleTrainingsGraph',
    ExerciseImage: 'imageViewerGraph',
    'PlanEditor.Existing': 'planEditorGraph',
  }
  return aliases[route] ?? route[0].toLowerCase() + route.slice(1).replaceAll('.', '') + 'Graph'
}

export function checkRoutes(index, capabilities, screen, registry, host) {
  const code = text => text.replace(/\/\*[\s\S]*?\*\/|\/\/[^\n]*/g, ' ')
  const registered = matches(code(registry), /^\s*subclass\(Screen\.([\w.]+)::class\)/gm)
  const source = code(screen)
  const declaration = /^\s*data\s+(?:object|class)\s+(\w+)\s*(?:\([^)]*\))?\s*:\s*(\w+)/gm
  const leaves = [...source.matchAll(declaration)].map(([, name, parent]) =>
    parent === 'Screen' ? name : `${parent}.${name}`)
  if (leaves.length !== matches(source, /^\s*data\s+(?:object|class)\s+(\w+)/gm).length) {
    throw Error('Unsupported Screen declaration')
  }
  compare('Screen', registered, new Set(leaves))
  const routes = registered.map(route => route.replace(/^BottomBar\./, ''))
  const graphs = matches(code(host), /^\s*([a-z]\w*Graph)\s*\(/gm)
  const expected = new Set(routes.map(graphName))
  if (expected.size !== routes.length) throw Error('Multiple routes map to the same graph')
  compare('Navigation host', graphs, expected)
  compare('Entry point', ownershipRows(index, 'Entry points', capabilities), new Set(routes))
}

export function checkCoverageLinks(root, index) {
  for (const link of matches(index, /\]\(([^)]+)\)/g)) {
    const [file] = link.split('#')
    if (file && !/^https?:\/\//.test(file) && !existsSync(join(root, 'openspec', file))) {
      throw Error(`Broken coverage link: ${link}`)
    }
  }
}

function checkSource(root, sources, evidence, where) {
  const match = /^\[([^\]]+)\]\(\.\.\/\.\.\/([^()]+)\) `([^`]+)`$/.exec(evidence)
  if (!match) throw Error(`${where}: Invalid coverage or evidence`)
  const [, label, file, anchor] = match
  const path = resolve(root, file)
  const source = existsSync(path) && realpathSync(path)
  if (!source || relative(root, source).startsWith('..' + sep) || basename(source) !== label || !statSync(source).isFile()) {
    throw Error(`${where}: Invalid evidence path: ${file}`)
  }
  if (!sources.has(source)) sources.set(source, read(source))
  if (!sources.get(source).includes(anchor)) throw Error(`${where}: Missing evidence anchor in ${file}: ${anchor}`)
}

export function checkScenarios(root, inventory) {
  root = realpathSync(root)
  const expected = new Set()
  for (const [id, titles] of inventory) {
    for (const title of titles) {
      const key = `${id}: ${title}`
      if (expected.has(key)) throw Error(`Duplicate scenario title in ${key}`)
      expected.add(key)
    }
  }
  const tables = join(root, 'openspec/verification')
  const rows = []
  const sources = new Map()
  for (const page of readdirSync(tables).sort()) {
    if (!page.endsWith('.md') || page === 'README.md') continue
    let id
    for (const [number, raw] of read(join(tables, page)).split(/\r?\n/).entries()) {
      const line = raw.trim()
      const where = `${page}:${number + 1}`
      if (line.startsWith('## ')) {
        id = /^## \[([^\]]+)\]\(\.\.\/specs\/\1\/spec\.md\)$/.exec(line)?.[1]
        if (!inventory.has(id)) throw Error(`${where}: Invalid capability heading`)
      }
      if (!line.startsWith('|') || line.startsWith('| Scenario | Coverage |') || line.startsWith('| --- | --- |')) continue
      const cells = line.replace(/^\||\|$/g, '').split('|').map(cell => cell.trim())
      if (!id || cells.length !== 4 || cells.includes('')) throw Error(`${where}: Expected four nonempty cells`)
      const [title, status, evidence] = cells
      rows.push(`${id}: ${title}`)
      if (status === 'Gap' && evidence === '—') continue
      if (!['Automated', 'Partial'].includes(status)) throw Error(`${where}: Invalid coverage for ${title}`)
      checkSource(root, sources, evidence, where)
    }
  }
  compare('Scenario', rows, expected)
  return rows.length
}

function check() {
  const root = realpathSync(process.cwd())
  const report = cli('doctor')
  if (!report.root.healthy || realpathSync(report.root.path) !== root) throw Error(JSON.stringify(report))
  const index = read('openspec/coverage.md').replaceAll('\r\n', '\n')
  const capabilities = new Set(cli('list', '--specs').specs.map(s => s.id))
  checkCapabilities(index, capabilities)
  checkCoverageLinks(root, index)
  const navigation = 'core/ui/navigation/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/navigation'
  checkRoutes(index, capabilities, read(join(navigation, 'Screen.kt')), read(join(navigation, 'ScreenSerialization.kt')),
    read('app/common/src/commonMain/kotlin/io/github/stslex/workeeper/host/AppNavigationHost.kt'))
  const modules = new Set(matches(read('settings.gradle.kts'), /^include\("(:[^"]+)"\)/gm))
  const moduleRows = ownershipRows(index, 'Module ownership', capabilities)
  compare('Gradle module', moduleRows.map(owner => /^`(:[^`]+)`$/.exec(owner)?.[1]), modules)
  const workflows = new Set(readdirSync('.github/workflows').filter(name => /\.ya?ml$/.test(name)))
  const workflowRows = ownershipRows(index, 'Workflow ownership', capabilities)
  compare('Workflow', workflowRows.map(owner => /^\[[^\]]+\]\(\.\.\/\.github\/workflows\/([^()]+)\)$/.exec(owner)?.[1]), workflows)
  const archives = cli('list', '--archived').changes
  const dirs = readdirSync('openspec/changes/archive', { withFileTypes: true }).filter(dir => dir.isDirectory())
  compare('Archive', archives.map(change => change.name), new Set(dirs.map(dir => dir.name)))
  checkArchives(root, index, capabilities, archives)
  const inventory = new Map()
  for (const id of capabilities) {
    const { requirements } = cli('show', id, '--type', 'spec')
    inventory.set(id, requirements.flatMap(r => r.scenarios.map(s => s.name)))
  }
  const scenarios = checkScenarios(root, inventory)
  for (const scope of ['--all', '--archived']) {
    execFileSync('openspec', ['validate', scope, '--strict', '--no-interactive'], { stdio: 'inherit' })
  }
  console.log(`Verified ${capabilities.size} capabilities, ${scenarios} scenarios, ${modules.size} modules and ${workflows.size} workflows`)
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) check()
