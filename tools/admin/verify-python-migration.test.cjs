'use strict';
const assert = require('node:assert/strict');
const {test} = require('node:test');
const {readProjectScripts, classify, referenceAudit} = require('./verify-python-migration.cjs');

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
