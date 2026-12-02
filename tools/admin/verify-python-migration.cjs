'use strict';

// First-party Python migration closure check. It audits remaining source and
// executable Python entry points, not equivalence of native implementations.
// Parity still requires native tests and a per-operation coverage review.
const fs = require('node:fs');
const path = require('node:path');
const {execFileSync} = require('node:child_process');

function readProjectScripts(toml = '') {
  const scripts = [];
  let inScripts = false;
  for (const raw of toml.split(/\r?\n/)) {
    const line = raw.trim();
    const section = line.match(/^\[([^\]]+)\]$/);
    if (section) {
      inScripts = section[1] === 'project.scripts';
      continue;
    }
    if (!inScripts || line.startsWith('#') || line.length === 0) continue;
    const entry = line.match(/^([A-Za-z_][\w.-]*)\s*=\s*["']([\w.]+:[\w.]+)["'](?:\s*#.*)?$/);
    if (entry) scripts.push({name: entry[1], target: entry[2]});
  }
  return scripts.sort((a, b) => a.name.localeCompare(b.name));
}

function classify(trackedPaths, pyproject = '') {
  const files = trackedPaths.filter(p => p.endsWith('.py')).sort();
  const app = files.filter(p => p.startsWith('connectors/host/python/camarodiagconnectors/'));
  const tests = files.filter(p => p.startsWith('connectors/host/python/tests/'));
  const j1979 = name => /^(?:test_)?j1979(?:_|\.)/.test(path.posix.basename(name));
  const scripts = readProjectScripts(pyproject);
  // No other Python files may disappear from the closure check by accident.
  const other = files.filter(p => !app.includes(p) && !tests.includes(p));
  // Every [project.scripts] entry in this first-party pyproject is a Python
  // callable, not only those using today's camarodiagconnectors package name.
  const unresolvedEntrypoints = scripts;
  return {
    schema: 'camarodiag-python-migration-inventory-v1',
    remaining: {
      total: files.length,
      hostModules: app.length,
      hostTests: tests.length,
      other: other.length,
      j1979Modules: app.filter(j1979).length,
      j1979Tests: tests.filter(j1979).length,
      nonJ1979Modules: app.filter(p => !j1979(p)).length,
      nonJ1979Tests: tests.filter(p => !j1979(p)).length,
      pythonConsoleEntrypoints: unresolvedEntrypoints.length
    },
    modules: app,
    tests,
    otherFiles: other,
    pythonConsoleEntrypoints: unresolvedEntrypoints,
    // This proves only the absence of Python sources and entrypoints; it does
    // NOT certify parity, ECU behavior, or any successful native test run.
    sourceRemovalComplete: files.length === 0 && unresolvedEntrypoints.length === 0
  };
}

function trackedFiles(repo) {
  return execFileSync('git', ['-C', repo, 'ls-files', '-z', '--', '*.py'],
    {encoding: 'utf8'}).split('\0').filter(Boolean);
}

function run(argv = process.argv.slice(2)) {
  const unexpected = argv.filter(x => !['--strict', '--json'].includes(x));
  if (unexpected.length) throw new Error('Unknown options: ' + unexpected.join(', '));
  const repo = path.resolve(__dirname, '../..');
  const tomlPath = path.join(repo, 'connectors/host/python/pyproject.toml');
  const report = classify(trackedFiles(repo), fs.existsSync(tomlPath) ? fs.readFileSync(tomlPath, 'utf8') : '');
  if (argv.includes('--json')) {
    process.stdout.write(JSON.stringify(report, null, 2) + '\n');
  } else {
    const n = report.remaining;
    process.stdout.write('Remaining first-party Python: ' + n.total + ' files (' + n.hostModules +
      ' modules, ' + n.hostTests + ' tests, ' + n.other + ' other); J1979: ' +
      n.j1979Modules + ' modules + ' + n.j1979Tests +
      ' tests; Python console entrypoints: ' + n.pythonConsoleEntrypoints + '.\n');
    for (const e of report.pythonConsoleEntrypoints) {
      process.stdout.write('  Python CLI: ' + e.name + ' -> ' + e.target + '\n');
    }
  }
  if (argv.includes('--strict') && !report.sourceRemovalComplete) {
    process.stderr.write('Python migration closure BLOCKED: source/CLI still present; native functional parity is not certified.\n');
    process.exitCode = 1;
  }
  return report;
}

module.exports = {readProjectScripts, classify, trackedFiles, run};
if (require.main === module) run();
