import assert from 'node:assert/strict'
import { mkdirSync, mkdtempSync, realpathSync, rmSync, symlinkSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { checkArchives, checkCapabilities, checkCoverageLinks, checkRoutes, checkScenarios } from './check_openspec.mjs'

const heading = '## [history](../specs/history/spec.md)\n'
const row = '| Undo | Automated | [HistoryTest.kt](../../HistoryTest.kt) `undoKeepsHistory` | Row survives. |\n'

function fixture(t) {
  const root = realpathSync(mkdtempSync(join(tmpdir(), 'contracts-')))
  t.after(() => rmSync(root, { force: true, recursive: true }))
  const tables = join(root, 'openspec/verification')
  mkdirSync(tables, { recursive: true })
  const source = join(root, 'HistoryTest.kt')
  writeFileSync(source, 'fun undoKeepsHistory()\n')
  function check(rows, titles = ['Undo']) {
    writeFileSync(join(tables, 'workouts.md'), heading + rows)
    return checkScenarios(root, new Map([['history', titles]]))
  }
  return { root, source, check }
}

test('preserves coverage levels and a scenario named Scenario', t => {
  const { check } = fixture(t)
  assert.equal(check(row), 1)
  assert.equal(check(row.replace('Automated', 'Partial')), 1)
  assert.equal(check('| Undo | Gap | — | Check storage after undo. |'), 1)
  assert.equal(check(row.replace('Undo', 'Scenario'), ['Scenario']), 1)
})

test('rejects a missing row', t => {
  assert.throws(() => fixture(t).check(''), /Missing .*history.*Undo/)
})

test('rejects a duplicate row', t => {
  const { check } = fixture(t)
  assert.throws(() => check(row + row), /Scenario inventory mismatch/)
  assert.throws(() => check(row + '  ' + row), /Scenario inventory mismatch/)
})

test('resolves evidence in a symlinked checkout', t => {
  const { root, check } = fixture(t)
  const checkout = join(root, 'alias')
  symlinkSync(root, checkout, 'dir')
  check(row)
  assert.equal(checkScenarios(checkout, new Map([['history', ['Undo']]])), 1)
})

test('checks local target files even when links contain fragments', t => {
  const { root, check } = fixture(t)
  check(row)
  checkCoverageLinks(root, '[here](#here) [remote](https://example.org/#here) [Undo](verification/workouts.md#history)')
  assert.throws(() => checkCoverageLinks(root, '[Undo](verification/removed.md#history)'), /Broken coverage link/)
})

test('rejects a missing anchor', t => {
  const { check, source } = fixture(t)
  writeFileSync(source, 'fun anotherTest()\n')
  assert.throws(() => check(row), /Missing evidence anchor/)
})

test('rejects missing evidence and symlinks outside the repository', t => {
  const { check, root } = fixture(t)
  const missing = row.replaceAll('HistoryTest.kt', 'Missing.kt')
  assert.throws(() => check(missing), /Invalid evidence path/)
  symlinkSync(import.meta.filename, join(root, 'Missing.kt'))
  assert.throws(() => check(missing), /Invalid evidence path/)
  for (const status of ['Automated', 'Partial', 'Unknown']) {
    assert.throws(() => check(`| Undo | ${status} | — | Only a claim. |`), /Invalid coverage/)
  }
})

test('rejects retired scenarios, repeated titles and empty inventories', t => {
  const { check } = fixture(t)
  assert.throws(() => check(row + row.replace('Undo', 'Former')), /extra .*Former/)
  assert.throws(() => check(row, ['Undo', 'Undo']), /Duplicate scenario title/)
  assert.throws(() => check('', []), /Scenario inventory mismatch/)
})

test('rejects an empty capability inventory even when the index is empty', () => {
  assert.throws(() => checkCapabilities('', new Set()), /Capability inventory mismatch/)
})

test('a new capability needs an index entry and a discoverable archive', t => {
  const { root } = fixture(t)
  const name = '2026-01-01-baseline-history'
  const dir = join(root, 'openspec/changes/archive', name)
  const index = `[history](changes/archive/${name}/design.md)`
  mkdirSync(join(dir, 'specs/history'), { recursive: true })
  for (const file of ['.openspec.yaml', 'tasks.md', 'design.md', 'specs/history/spec.md']) {
    writeFileSync(join(dir, file), 'fixture')
  }
  writeFileSync(join(dir, 'proposal.md'), '- `history`: captured')
  const entries = [{ name, totalTasks: 1, completedTasks: 1 }]
  assert.throws(() => checkArchives(root, index, ['history'], []), /without archived specs.*history/)
  checkArchives(root, index, ['history'], entries)
  assert.throws(() => checkArchives(root, index, ['history', 'library'], entries), /without archived specs.*library/)
  const capabilities = new Set(['history', 'library'])
  const current = '[history](specs/history/spec.md)'
  assert.throws(() => checkCapabilities(current, capabilities), /Missing library/)
  checkCapabilities(current + ' [library](specs/library/spec.md)', capabilities)
  const next = '2026-01-02-add-library'
  const change = join(root, 'openspec/changes/archive', next)
  mkdirSync(join(change, 'specs/library'), { recursive: true })
  for (const file of ['.openspec.yaml', 'proposal.md', 'tasks.md', 'specs/library/spec.md']) {
    writeFileSync(join(change, file), 'fixture')
  }
  checkArchives(root, index, capabilities, [...entries, { name: next, totalTasks: 2, completedTasks: 2 }])
})

test('non-baseline archives require artifacts and completed tasks even without spec deltas', t => {
  const { root } = fixture(t)
  const name = '2026-01-02-internal'
  const dir = join(root, 'openspec/changes/archive', name)
  mkdirSync(dir, { recursive: true })
  const check = (totalTasks, completedTasks) => checkArchives(root, '', [], [{ name, totalTasks, completedTasks }])
  for (const file of ['proposal.md', '.openspec.yaml', 'tasks.md']) {
    assert.throws(() => check(1, 1), error => error.code === 'ENOENT' && error.path === join(dir, file))
    writeFileSync(join(dir, file), ' ')
    assert.throws(() => check(1, 1), /Empty archive artifact/)
    writeFileSync(join(dir, file), 'fixture')
  }
  assert.throws(() => check(0, 0), /Incomplete tasks/)
  assert.throws(() => check(2, 1), /Incomplete tasks/)
})

test('entry points require complete contract lists and match registered screens', () => {
  const index = '## Entry points\n| Route | Primary behavior |\n| --- | --- |\n' +
    '| Home | `history` |\n| PlanEditor.Existing | `plans` |\n'
  const screen = 'data object Home : BottomBar\ndata class Existing(val id: String) : PlanEditor'
  const registry = 'subclass(Screen.BottomBar.Home::class)\nsubclass(Screen.PlanEditor.Existing::class)'
  const host = 'homeGraph()\nplanEditorGraph()'
  const check = (table, declarations = screen, serialized = registry, mounted = host) =>
    checkRoutes(table, new Set(['history', 'plans']), declarations, serialized, mounted)
  check(index)
  for (const value of ['', 'history', '`missing`', '`history`, plans']) {
    assert.throws(() => check(index.replace('`history`', value)), /Invalid contract IDs for Home/)
  }
  assert.throws(() => check(index.replace('Home', 'Removed')), /Missing Home, extra Removed/)
  assert.throws(() => check(index + '| Home | `plans` |\n'), /Entry point inventory mismatch/)
  assert.throws(() => check(index + '  | Home | `plans` |\n'), /Entry point inventory mismatch/)
  assert.throws(() => check(index + index), /Duplicate section/)
  assert.throws(() => check(index.replace('Route | Primary behavior', 'Home | `history`')), /Invalid table/)
  assert.throws(() => check(index.replace('| --- | --- |', '| Extra | `plans` |')), /Invalid table/)
  assert.throws(() => check(index, screen + '\ndata object Other : Screen'), /Screen inventory mismatch/)
  assert.throws(() => check(index, screen + '\ndata class Other(val id: Int = next()) : Screen'), /Unsupported Screen/)
  assert.throws(() => check(index, screen, registry.replace('PlanEditor.', 'Other.')), /Screen inventory mismatch/)
  const orphan = host.replace('homeGraph()', '/* homeGraph() */\n.reportScreenPlace<Screen.BottomBar.Home>()')
  assert.throws(() => check(index, screen, registry, orphan), /Navigation host inventory mismatch/)
  const sibling = [index + '| PlanEditor.New | `plans` |\n', screen + '\ndata object New : PlanEditor',
    registry + '\nsubclass(Screen.PlanEditor.New::class)']
  assert.throws(() => check(...sibling, host), /Navigation host inventory mismatch/)
  check(...sibling, host + '\nplanEditorNewGraph()')
  check(index + '| Other.Existing | `plans` |\n', screen + '\ndata object Existing : Other',
    registry + '\nsubclass(Screen.Other.Existing::class)', host + '\notherExistingGraph()')
})
