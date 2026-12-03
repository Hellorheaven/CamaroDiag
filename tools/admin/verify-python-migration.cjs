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
    if (!entry) {
      // Do not report zero Python entry points when a new TOML declaration
      // uses a shape the migration auditor cannot yet interpret.
      throw new Error('Unsupported [project.scripts] declaration: ' + line);
    }
    scripts.push({name: entry[1], target: entry[2]});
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

// Audit retained historical source references without importing modules or
// executing any Python. This proves reference consistency, NOT native parity.
function referenceAudit(trackedPaths, pyproject, readFile) {
  const root = 'connectors/host/python/camarodiagconnectors/';
  const paths = trackedPaths.filter(name => name.endsWith('.py'));
  const present = new Set(paths);
  const missing = [];
  const checked = [];
  const patterns = [
    /^\s*from\s+\.([A-Za-z_]\w*)\s+import\b/gm,
    /^\s*from\s+camarodiagconnectors\.([A-Za-z_]\w*)\s+import\b/gm,
    /^\s*import\s+camarodiagconnectors\.([A-Za-z_]\w*)\b/gm
  ];
  const contents = new Map();
  for (const filename of paths) {
    if (!filename.startsWith(root) &&
        !filename.startsWith('connectors/host/python/tests/')) continue;
    let source;
    try {source = readFile(filename);} catch (error) {
      missing.push({source: filename, module: null, reason: 'UNREADABLE_TRACKED_SOURCE'});
      continue;
    }
    contents.set(filename, source);
    checked.push(filename);
    for (const pattern of patterns) {
      pattern.lastIndex = 0;
      for (const match of source.matchAll(pattern)) {
        if (!present.has(root + match[1] + '.py'))
          missing.push({source: filename, module: match[1], reason: 'MISSING_INTERNAL_IMPORT'});
      }
    }
  }
  // Package-root imports do not look like "from .foo import bar".
  // Check module removal without rejecting attributes defined in __init__.
  const init = contents.get(root + '__init__.py') || '';
  const packageImports = /^\s*from\s+(?:\.|camarodiagconnectors)\s+import\s+([^\r\n#]+)/gm;
  for (const [filename, source] of contents) {
    for (const match of source.matchAll(packageImports)) {
      for (const entry of match[1].replace(/[()]/g, '').split(',')) {
        // Relative imports in test files resolve inside the tests package,
        // not camarodiagconnectors. Only qualified imports are root-scoped.
        if (match[0].includes('from . import') && !filename.startsWith(root)) continue;
        const name = entry.trim().split(/\s+as\s+/)[0].trim();
        if (!/^[A-Za-z_]\w*$/.test(name) || name === '*') continue;
        if (present.has(root + name + '.py')) continue;
        const defined = new RegExp('^\\s*(?:def|class)\\s+' + name +
          '\\b|^\\s*' + name + '\\s*=', 'm');
        const exported = new RegExp('^\\s*from\\s+\\S+\\s+import\\s+.*\\b' +
          name + '\\b', 'm');
        if (!defined.test(init) && !exported.test(init))
          missing.push({source: filename, module: name,
            reason: 'MISSING_PACKAGE_IMPORT'});
      }
    }
  }
  for (const script of readProjectScripts(pyproject)) {
    const [moduleName, functionName] = script.target.split(':');
    if (!moduleName.startsWith('camarodiagconnectors.')) continue;
    const module = moduleName.slice('camarodiagconnectors.'.length);
    const target = root + module.replaceAll('.', '/') + '.py';
    if (!present.has(target)) {
      missing.push({source: 'connectors/host/python/pyproject.toml',
        module, reason: 'MISSING_SCRIPT_MODULE'});
      continue;
    }
    let source = contents.get(target);
    if (source === undefined) {
      try {source = readFile(target);} catch (error) {source = '';}
    }
    // TOML parser only admits word-type entrypoint names. No dynamic regex.
    if (!new RegExp('^\\s*(?:async\\s+)?def\\s+' + functionName + '\\s*\\(', 'm').test(source))
      missing.push({source: 'connectors/host/python/pyproject.toml',
        module, reason: 'MISSING_SCRIPT_FUNCTION'});
  }
  missing.sort((a,b) =>
    (a.source + '/' + a.module + '/' + a.reason).localeCompare(
      b.source + '/' + b.module + '/' + b.reason));
  return {checkedSources: checked.length, missingReferences: missing,
    referencesValid: missing.length === 0};
}


// Inventory retained static Python callers before retiring a native-ported
// module. This is intentionally conservative: dynamic imports, subprocess
// invocations, external users and native consumers remain outside its scope.
function consumerAudit(trackedPaths, pyproject, readFile) {
  const root = 'connectors/host/python/camarodiagconnectors/';
  const python = trackedPaths.filter(name => name.endsWith('.py')).sort();
  const modulePaths = python.filter(name => name.startsWith(root) &&
    name !== root + '__init__.py');
  const modules = new Map(modulePaths.map(filename => {
    const name = filename.slice(root.length, -3);
    return [name, {name, path: filename, importedBy: new Set(), consoleEntrypoints: new Set()}];
  }));
  const unreadable = [];
  const direct = [
    /^\s*from\s+\.([A-Za-z_]\w*)\s+import\b/gm,
    /^\s*from\s+camarodiagconnectors\.([A-Za-z_]\w*)\s+import\b/gm,
    /^\s*import\s+camarodiagconnectors\.([A-Za-z_]\w*)\b/gm
  ];
  for (const filename of python) {
    let source;
    try { source = readFile(filename); }
    catch (error) { unreadable.push(filename); continue; }
    const imported = new Set();
    for (const pattern of direct) {
      pattern.lastIndex = 0;
      for (const match of source.matchAll(pattern)) imported.add(match[1]);
    }
    const fromPackage = /^\s*from\s+(\.|camarodiagconnectors)\s+import\s+([^\r\n#]+)/gm;
    for (const match of source.matchAll(fromPackage)) {
      if (match[1] === '.' && !filename.startsWith(root)) continue;
      for (const token of match[2].replace(/[()]/g, '').split(',')) {
        const name = token.trim().split(/\s+as\s+/)[0].trim();
        if (/^[A-Za-z_]\w*$/.test(name)) imported.add(name);
      }
    }
    for (const name of imported) {
      const row = modules.get(name);
      if (row && row.path !== filename) row.importedBy.add(filename);
    }
  }
  for (const entry of readProjectScripts(pyproject)) {
    const qualified = /^camarodiagconnectors\.([A-Za-z_]\w*):[A-Za-z_]\w*$/.exec(entry.target);
    if (qualified && modules.has(qualified[1]))
      modules.get(qualified[1]).consoleEntrypoints.add(entry.name);
  }
  return {
    scope: 'TRACKED_STATIC_PYTHON_IMPORTS_ONLY',
    excludes: ['dynamic_imports', 'subprocess_calls', 'native_callers', 'external_consumers'],
    unreadableSources: unreadable,
    modules: [...modules.values()].map(row => ({
      name: row.name,
      path: row.path,
      importedBy: [...row.importedBy].sort(),
      consoleEntrypoints: [...row.consoleEntrypoints].sort()
    }))
  };
}

function trackedFiles(repo) {
  return execFileSync('git', ['-C', repo, 'ls-files', '-z', '--', '*.py'],
    {encoding: 'utf8'}).split('\0').filter(Boolean);
}

function run(argv = process.argv.slice(2)) {
  const unexpected = argv.filter(x => !['--strict', '--json', '--check-references', '--consumers'].includes(x));
  if (unexpected.length) throw new Error('Unknown options: ' + unexpected.join(', '));
  const repo = path.resolve(__dirname, '../..');
  const tomlPath = path.join(repo, 'connectors/host/python/pyproject.toml');
  const toml = fs.existsSync(tomlPath) ? fs.readFileSync(tomlPath, 'utf8') : '';
  const tracked = trackedFiles(repo);
  const report = classify(tracked, toml);
  report.referenceIntegrity = referenceAudit(tracked, toml,
    filename => fs.readFileSync(path.join(repo, filename), 'utf8'));
  if (argv.includes('--consumers')) {
    report.staticConsumers = consumerAudit(tracked, toml,
      filename => fs.readFileSync(path.join(repo, filename), 'utf8'));
  }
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
    process.stdout.write('Remaining Python import/CLI references: ' +
      report.referenceIntegrity.missingReferences.length + ' unresolved.\n');
    if (report.staticConsumers) {
      process.stdout.write('Static Python imports only (not native/dynamic consumers):\n');
      for (const row of report.staticConsumers.modules) {
        process.stdout.write('  ' + row.name + ': ' + row.importedBy.length +
          ' Python source consumer(s), ' + row.consoleEntrypoints.length +
          ' Python console entrypoint(s)\n');
      }
      if (report.staticConsumers.unreadableSources.length) {
        process.stdout.write('  Unreadable tracked sources: ' +
          report.staticConsumers.unreadableSources.length + '\n');
      }
    }
  }
  if ((argv.includes('--strict') || argv.includes('--check-references')) &&
      !report.referenceIntegrity.referencesValid) {
    process.stderr.write('Python migration reference check FAILED: stale import or console entrypoint.\n');
    process.exitCode = 1;
  }
  if (argv.includes('--strict') && !report.sourceRemovalComplete) {
    process.stderr.write('Python migration closure BLOCKED: source/CLI still present; native functional parity is not certified.\n');
    process.exitCode = 1;
  }
  return report;
}

module.exports = {readProjectScripts, classify, referenceAudit, consumerAudit, trackedFiles, run};
if (require.main === module) run();
