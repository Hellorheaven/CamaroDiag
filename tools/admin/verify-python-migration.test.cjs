'use strict';
const assert = require('node:assert/strict');
const {test} = require('node:test');
const {readProjectScripts, classify} = require('./verify-python-migration.cjs');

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
  assert.equal(audit.remaining.pythonConsoleEntrypoints, 1);
  assert.equal(audit.sourceRemovalComplete, false);
});

test('zero first-party Python sources and entrypoints satisfies only source removal', () => {
  const audit = classify(['main.cpp', 'app/src/main/java/Feature.kt'], '');
  assert.equal(audit.sourceRemovalComplete, true);
  assert.equal(audit.remaining.total, 0);
});
