'use strict';
// Local opt-in for read-only clones of the public distribution repository.
// Keep hook bodies self-contained. No dependency on a path inside either checkout.
const fs = require('node:fs');
const path = require('node:path');
const {execFileSync} = require('node:child_process');

const names = ['pre-push', 'pre-commit', 'pre-merge-commit'];
const body = `#!/bin/sh
echo "CamaroDiag Knowledge: read-only clone. Use corpus-intake.cjs send from CamaroDiag for encrypted imports." >&2
exit 1
`;
function protect(dir, remove = false) {
  if (!dir) throw Error('Specify the path of a Knowledge clone.');
  const env = {...process.env};
  for (const k of Object.keys(env)) if (k.startsWith('GIT_')) delete env[k];
  const git = (...args) => execFileSync('git', args, {
    cwd: dir, env, encoding:'utf8', stdio:['ignore','pipe','pipe']
  }).trim();
  const origin = git('remote','get-url','--all','origin');
  if (!/^(?:https:\/\/github\.com\/|git@github\.com:|ssh:\/\/git@github\.com\/)Hellorheaven\/CamaroDiag-Knowledge(?:\.git)?\/?$/i.test(origin) ||
      git('rev-parse','--is-inside-work-tree') !== 'true') {
    throw Error('Expected Hellorheaven/CamaroDiag-Knowledge as origin.');
  }
  const dotGit = git('rev-parse','--absolute-git-dir');
  const hooks = path.join(dotGit,'hooks');
  if (path.resolve(git('rev-parse','--path-format=absolute','--git-path','hooks')) !== hooks ||
      path.resolve(git('rev-parse','--path-format=absolute','--git-common-dir')) !== path.resolve(dotGit)) {
    throw Error('Custom hook directory or linked worktree. No change made.');
  }
  if (!fs.existsSync(hooks) && !remove) fs.mkdirSync(hooks,{mode:0o700});
  if (!fs.lstatSync(hooks).isDirectory()) throw Error('Unsafe hooks directory.');
  const files = names.map(name => path.join(hooks,name));
  const owned = files.filter(file => {
    const stat = fs.lstatSync(file,{throwIfNoEntry:false});
    if (!stat) return false;
    if (!stat.isFile() || stat.size !== Buffer.byteLength(body) || fs.readFileSync(file,'utf8') !== body)
      throw Error('Existing hook detected. No hooks replaced or removed.');
    if (!remove && process.platform !== 'win32' && !(stat.mode & 0o100))
      throw Error('Protection hook is not executable.');
    return true;
  });
  if (remove) {
    for (const file of owned) fs.unlinkSync(file);
  } else {
    for (const file of files) if (!owned.includes(file))
      fs.writeFileSync(file,body,{mode:0o700,flag:'wx'});
  }
}

if (require.main === module) {
  try {
    const [mode, dir, ...extra] = process.argv.slice(2);
    if (!['install','remove'].includes(mode) || !dir || extra.length)
      throw Error('Usage: node protect-knowledge.cjs install|remove <Knowledge clone>');
    protect(dir,mode==='remove');
    console.log(mode==='install' ? 'Knowledge local commits and pushes blocked.' : 'Local Knowledge hooks removed.');
  } catch (e) {
    console.error(e.code || e.status ? 'Cannot access clone or hooks.' : e.message);
    process.exitCode = 1;
  }
}
module.exports = {protect};
