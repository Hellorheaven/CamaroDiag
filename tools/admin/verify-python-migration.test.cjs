'use strict';
const assert = require('node:assert/strict');
const {test} = require('node:test');
const {readProjectScripts, classify, referenceAudit, consumerAudit, embeddedPythonAudit} = require('./verify-python-migration.cjs');

test('inventory keeps J1979, other host modules and all tests distinct', () => {
  const audit = classify([
    'connectors/host/python/camarodiagconnectors/j1979_drive_cycle.py',
    'connectors/host/python/camarodiagconnectors/doip.py',
    'connectors/host/python/camarodiagconnectors/__init__.py',
    'connectors/host/python/tests/test_j1979_drive_cycle.py',
    'connectors/host/python/tests/test_doip.py',
    'tools/legacy/my_script.py',
    'pc-bridge/Main.cs'
  ], '[project.scripts]\ncamarodiagconnectors-j1979 = "camarodiagconnectors.j1979_cli:main"\n');
  assert.deepEqual(audit.remaining, {
    total: 6, hostModules: 3, hostTests: 2, other: 1,
    j1979Modules: 1, j1979Tests: 1, nonJ1979Modules: 2,
    nonJ1979Tests: 1, pythonConsoleEntrypoints: 1
  });
  assert.equal(audit.sourceRemovalComplete, false);
});

test('non-python package scripts cannot masquerade as Python entrypoints', () => {
  const toml = '[project]\nname = "test"\n' +
    '[project.scripts]\ncmd = "camarodiagconnectors.j1979_cli:main"\n' +
    'another = "othermodule.start:main" # valid\n' +
    '[tool.setuptools]\nnot_a_script = "camarodiagconnectors.fake:main"\n';
  assert.deepEqual(readProjectScripts(toml), [
    {name:'another', target:'othermodule.start:main'},
    {name:'cmd', target:'camarodiagconnectors.j1979_cli:main'}
  ]);
  const audit = classify([], toml);
  assert.equal(audit.remaining.pythonConsoleEntrypoints, 2);
  assert.equal(audit.sourceRemovalComplete, false);
});

test('unknown Python console entrypoint declarations fail closed', () => {
  assert.throws(
    () => readProjectScripts('[project.scripts]\nlauncher = { ref = "camarodiagconnectors.j1979_cli:main" }\n'),
    /Unsupported \[project.scripts\] declaration/
  );
  assert.throws(
    () => classify([], '[project.scripts]\nlauncher = ["camarodiagconnectors.j1979_cli:main"]\n'),
    /Unsupported \[project.scripts\] declaration/
  );
});

test('zero first-party Python sources and entrypoints satisfies only source removal', () => {
  const audit = classify(['main.cpp', 'app/src/main/java/Feature.kt'], '');
  assert.equal(audit.sourceRemovalComplete, true);
  assert.equal(audit.remaining.total, 0);
});

test('removed Python modules cannot have retained internal import consumers', () => {
  const root = 'connectors/host/python/';
  const filenames = [
    root+'camarodiagconnectors/__init__.py',
    root+'camarodiagconnectors/j1979.py',
    root+'tests/test_j1979.py'
  ];
  const sources = {
    [filenames[0]]: '__version__="1"\n',
    [filenames[1]]: 'from .legacy_removed import decode\n',
    [filenames[2]]: 'from camarodiagconnectors.j1979 import scan\n'
  };
  const audit=referenceAudit(filenames,'',filename=>sources[filename]);
  assert.equal(audit.referencesValid,false);
  assert.deepEqual(audit.missingReferences,[{
    source:filenames[1],module:'legacy_removed',reason:'MISSING_INTERNAL_IMPORT'
  }]);
});

test('package imports cannot conceal removed Python modules', () => {
  const root='connectors/host/python/';
  const init=root+'camarodiagconnectors/__init__.py';
  const consumer=root+'tests/test_j1979.py';
  const goodModule=root+'camarodiagconnectors/j1979.py';
  const data={
    [init]:'__version__ = "1"\n',
    [consumer]:'from camarodiagconnectors import j1979, removed as missing\nfrom camarodiagconnectors import __version__\n',
    [goodModule]:'from . import disappeared\ndef scan(): pass\n'
  };
  const audit=referenceAudit([init, consumer, goodModule],'',name=>data[name]);
  assert.deepEqual(audit.missingReferences,[
    {source:goodModule,module:'disappeared',reason:'MISSING_PACKAGE_IMPORT'},
    {source:consumer,module:'removed',reason:'MISSING_PACKAGE_IMPORT'}
  ]);
});

test('Python entrypoints resolve to retained modules and callable definitions', () => {
  const root = 'connectors/host/python/';
  const files = [
    root+'camarodiagconnectors/__init__.py',
    root+'camarodiagconnectors/j1979.py',
    root+'camarodiagconnectors/j1979_cli.py',
    root+'tests/test_j1979.py'
  ];
  const data = {
    [files[0]]: '__version__="1"\n',
    [files[1]]: 'def scan(): pass\n',
    [files[2]]: 'from .j1979 import scan\n\ndef main(): pass\n',
    [files[3]]: 'from camarodiagconnectors.j1979 import scan\n'
  };
  const toml='[project.scripts]\ncli="camarodiagconnectors.j1979_cli:main"\n';
  const good=referenceAudit(files,toml,name=>data[name]);
  assert.equal(good.referencesValid,true);
  assert.equal(good.checkedSources,4);
  const bad=referenceAudit(files,toml.replace(':main',':missing'),name=>data[name]);
  assert.deepEqual(bad.missingReferences,[{
    source:'connectors/host/python/pyproject.toml',
    module:'j1979_cli',reason:'MISSING_SCRIPT_FUNCTION'
  }]);
});


test('static consumer graph distinguishes modules, console commands and package imports', () => {
  const root = 'connectors/host/python/';
  const init = root+'camarodiagconnectors/__init__.py';
  const engine = root+'camarodiagconnectors/j1979_legacy.py';
  const cli = root+'camarodiagconnectors/j1979_legacy_cli.py';
  const scaling = root+'camarodiagconnectors/j1979_status.py';
  const testFile = root+'tests/test_j1979_legacy.py';
  const contents = {
    [init]: '__version__ = "1"\n',
    [engine]: 'from .j1979_status import decode_response\n',
    [cli]: 'from . import j1979_legacy\nfrom .j1979_legacy import scan\n',
    [scaling]: 'def decode_response(): pass\n',
    [testFile]: 'from camarodiagconnectors import j1979_legacy_cli\n' +
      'from camarodiagconnectors.j1979_legacy import scan\n' +
      '# from camarodiagconnectors.removed import phantom\n'
  };
  const tracked = [init, engine, cli, scaling, testFile];
  const toml='[project.scripts]\nlegacy="camarodiagconnectors.j1979_legacy_cli:main"\n';
  const audit = consumerAudit(tracked, toml, name => contents[name]);
  assert.equal(audit.scope, 'TRACKED_STATIC_PYTHON_IMPORTS_ONLY');
  assert.deepEqual(audit.unreadableSources, []);
  const rows = Object.fromEntries(audit.modules.map(row => [row.name, row]));
  assert.deepEqual(rows.j1979_legacy.importedBy, [cli, testFile].sort());
  assert.deepEqual(rows.j1979_legacy_cli.importedBy, [testFile]);
  assert.deepEqual(rows.j1979_legacy_cli.consoleEntrypoints, ['legacy']);
  assert.deepEqual(rows.j1979_status.importedBy, [engine]);
  assert.deepEqual(rows.j1979_status.consoleEntrypoints, []);
});

test('static consumer graph makes unreadable sources and dynamic-call blind spots explicit', () => {
  const root='connectors/host/python/camarodiagconnectors/';
  const a=root+'j1979.py', b=root+'j1979_status.py';
  const audit=consumerAudit([a,b],'',path => {
    if(path===b)throw Error('missing');
    return 'importlib.import_module("camarodiagconnectors.j1979_status")\n';
  });
  assert.deepEqual(audit.unreadableSources, [b]);
  assert.equal(audit.modules.find(x=>x.name==='j1979_status').importedBy.length,0);
  assert.ok(audit.excludes.includes('dynamic_imports'));
});


test('workflow scan detects embedded first-party Python without misclassifying PlatformIO toolchain', () => {
  const a = '.github/workflows/android-ci.yml';
  const b = '.github/workflows/connectors-ci.yml';
  const c = '.github/workflows/other.yaml';
  const sources = {
    [a]: 'run: |\n  python3 - <<' + "'PY'" + '\n  print("test")\n  PY\n',
    [b]: '- uses: actions/setup-python@v6\n' +
      '- run: python -m pip install platformio==6.1.18\n' +
      '- run: python -m unittest discover -s tests -v\n' +
      '- run: python -m compileall -q camarodiagconnectors tests\n',
    [c]: '- run: python -c "print(2)"\n' +
      ' # python3 - <<PY  # a comment is not executable\n'
  };
  const report = embeddedPythonAudit([a,b,c,'docs/example.md'], name => sources[name]);
  assert.equal(report.scope, 'TRACKED_GITHUB_WORKFLOW_PYTHON_COMMANDS_ONLY');
  assert.deepEqual(report.unreadable, []);
  assert.equal(report.firstParty.length, 4);
  assert.equal(report.externalToolchain.length, 2);
  assert.deepEqual(report.firstParty.map(row => row.file), [a,b,b,c]);
  assert.ok(report.blindSpots.includes('other_script_formats'));
});

test('workflow migration scan fails closed for unreadable workflow sources', () => {
  const a='.github/workflows/ci.yml';
  const report=embeddedPythonAudit([a], () => { throw Error('unreadable'); });
  assert.deepEqual(report.unreadable, [a]);
  assert.equal(report.firstParty.length, 0);
});


test('workflow scanner blocks direct Python files and pytest, not only module and inline execution', () => {
  const file = '.github/workflows/native-check.yml';
  const body = [
    'name: testing',
    'jobs:',
    '  verify:',
    '    steps:',
    '      - run: python3 ./tools/internal_check.py',
    '      - run: python -B scripts/verify.py --strict',
    '      - run: pytest -q',
    '      - run: py -3 ./tools/scan.py',
    '      - run: python -m compileall camarodiagconnectors',
    '      - run: python -m pip install platformio==6.1.18',
    '      - run: python3 --version',
    '      - run: python -m venv /tmp/platformio',
    '      # python3 scripts/comment.py',
    '      - name: python3 scripts/descriptive_text.py'
  ].join('\\n');
  const audit=embeddedPythonAudit([file], ()=>body);
  assert.equal(audit.firstParty.length, 5);
  assert.equal(audit.externalToolchain.length, 3);
  assert.ok(audit.firstParty.some(row=>row.command==='python3 ./tools/internal_check.py'));
  assert.ok(audit.firstParty.some(row=>row.command==='pytest -q'));
});
