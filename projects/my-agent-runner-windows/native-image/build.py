"""Compile Missionary, trace the desktop protocol, then verify the native payload."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from zipfile import ZipFile


here = Path(__file__).resolve().parent
work = Path(sys.argv[1]).resolve()
stage = work / 'staging'
graal = Path(os.environ['GRAALVM_HOME']) / 'bin'
env = dict(os.environ, JAVA_HOME=str(graal.parent), PATH=str(graal) + ';' + os.environ['PATH'])
entries = sorted((work / 'cp').glob('*.jar'))
classes = work / 'classes'
compiled = work / 'desktop.jar'
metadata = work / 'metadata'
classes.mkdir()
metadata.mkdir()


def run(phase, args, cwd=work):
    print(f'Desktop: {phase}', flush=True)
    result = subprocess.run(args, cwd=cwd, env=env)
    if result.returncode:
        raise SystemExit(f'{phase} failed (exit {result.returncode})')


def classpath(*roots):
    return ';'.join(path.as_posix() for path in (*roots, *entries))


java = [graal / 'java.exe', '--enable-native-access=ALL-UNNAMED', '-XX:TieredStopAtLevel=1',
        f'-Duser.home={work / "home"}', f'-Dbaml.bridge.lib={stage / "bridge_java.dll"}']
run('Clojure AOT', [*java, f'-Dclojure.compile.path={classes}', '-Dclojure.compiler.direct-linking=true',
                    '-cp', classpath(classes, here), 'clojure.lang.Compile', 'desktop-main'])
run('AOT jar', [graal / 'jar.exe', 'cf0', compiled, '-C', classes, '.'])
# Trace the same first-launch conversion that the installed executable must pass.
legacy = work / 'legacy-profile'
run('seed stopped SQLite profile', [*java, '-cp', classpath(compiled), 'clojure.main', '-e', '''
(require '[com.zihao.my-agent-missionary.server :as server]
         '[com.zihao.agent-account.interface :as account]
         '[com.zihao.agent-session.store :as sessions])
(let [host (server/open! {:data-dir "legacy-profile" :origin "http://127.0.0.1:1" :store :sqlite})]
  (try
    (let [{:keys [user_id runner_id]} (account/local-start! (:accounts host))]
      (sessions/create! (sessions/open! "legacy-profile/server.sqlite") "before-upgrade" {:user-id user_id :runner-id runner_id
                        :config {:user-id user_id} :title "Before upgrade"})
      (spit "legacy-profile/runner-id" runner_id))
    (finally ((:shutdown! host)))))
(shutdown-agents)
'''])
env['DESKTOP_SMOKE_PROFILE'] = str(legacy)
# Exercise packaged channel initialization during tracing and native smoke.
# Without it Graal misses the reflective RSA public-key constructor.
channel = work / 'desktop-channel.json'
public_key = subprocess.check_output([
    'powershell.exe', '-NoProfile', '-Command',
    '$rsa = [Security.Cryptography.RSACryptoServiceProvider]::new(3072); '
    '$rsa.PersistKeyInCsp = $false; $rsa.ToXmlString($false)'], text=True).strip()
channel.write_text(json.dumps(dict(enabled=True, isolated=False, publicKey=public_key,
                                   version='0.0.0', source='https://example.invalid/manifest.json')), encoding='utf8')
smoke = [sys.executable, '-B', here / 'desktop_smoke.py', stage, tempfile.gettempdir()]
traced = [*java, f'-Dmy-agent.desktop-resources={work}', f'-agentlib:native-image-agent=config-merge-dir={metadata}',
          '-cp', classpath(compiled), 'desktop_main']
run('trace desktop + BAML + memory', [*smoke, *traced])
run('trace tailnet', [sys.executable, '-B', here / 'tailnet_smoke.py', stage, *traced])

# The tracing agent does not follow the disposable SCI child process.
worker = subprocess.run([*java, f'-agentlib:native-image-agent=config-merge-dir={metadata}',
                         '-cp', classpath(compiled), 'desktop_main', '--memory-worker'],
                        cwd=work, env=env, check=True,
                        input=b'["(mem/schema)" ["schema"]]\n{}\n', stdout=subprocess.PIPE)
assert worker.stdout.splitlines() == [b'[:call "schema" []]', b'[:result "{}"]'], worker.stdout

# Do not let Clojure fall back to compiling source at runtime. next.jdbc's
# properties request source resources, so exclude those properties by jar.
trace = metadata / 'reachability-metadata.json'
config = json.loads(trace.read_text(encoding='utf8'))
config['resources'] = [r for r in config['resources'] if not r.get('glob', '').endswith(('.clj', '.cljc'))]

# TypeRegistry and the wire codecs reflect over generated types and union
# arms. Provider responses can select types no build-time trace exercised.
baml_types = {'baml_sdk': set(), 'baml_bridge': set()}
for path in entries:
    with ZipFile(path) as jar:
        for name in jar.namelist():
            package = name.partition('/')[0]
            if package in baml_types and name.endswith('.class'):
                baml_types[package].add(name[:-6].replace('/', '.'))
for package, types in baml_types.items():
    if not types:
        raise SystemExit(f'Missing {package} classes on the Native Image classpath')
    print(f'Desktop: registering {len(types)} {package} classes for reflection', flush=True)
    config.setdefault('reflection', []).extend(
        {'type': name, 'allPublicConstructors': True, 'allPublicMethods': True}
        for name in sorted(types))

trace.write_text(json.dumps(config, sort_keys=True), encoding='utf8')
for path in entries:
    with ZipFile(path) as jar:
        if 'META-INF/native-image/io.github.seancorfield/next.jdbc/native-image.properties' in jar.namelist():
            jdbc = path.name
            break
else:
    raise SystemExit('Missing next.jdbc native-image properties; check the dependency version')

# A response file avoids cmd.exe's command length limit. The scheduler must
# start in the launched child, never on the image builder's heap.
args = work / 'image.args'
args.write_text('\n'.join([
    '--no-fallback', '-march=compatibility', '-Ob', '-J-Xmx12g', '--parallelism=8',
    '--enable-native-access=ALL-UNNAMED', '--initialize-at-run-time=missionary.impl.Sleep',
    '--initialize-at-build-time=baml_sdk.RelayProgram,com.huaban.analysis.jieba.JiebaSegmenter$SegMode',
    '--initialize-at-build-time=desktop_main,desktop_main__init,desktop_main$_main',
    '--exclude-config', '.*' + jdbc, '.*native-image[.]properties',
    f'"-H:ConfigurationFileDirectories={metadata.as_posix()}"', '-cp', f'"{classpath(compiled)}"',
    '-o', 'my-agent-server', 'desktop_main',
]), encoding='utf8')
run('Native Image', [graal / 'native-image.cmd', '@' + str(args)], stage)
# Baml.<clinit> allocates a ~24 KiB frame without probing each Windows guard
# page. Commit 128 KiB up front while keeping the default 1 MiB reserve.
run('configure server PE', ['editbin.exe', '/SUBSYSTEM:WINDOWS', '/STACK:1048576,131072',
                            'my-agent-server.exe'], stage)
# GraalVM passes UTF-8 path bytes to LoadLibraryA. Without a process ACP
# override, Windows decodes them using the machine's legacy code page.
run('embed server UTF-8 manifest', ['mt.exe', '-nologo', '-manifest', here / 'server.manifest',
                                    '-outputresource:my-agent-server.exe;#1'], stage)
# Test a fresh installation, not the workspace executable: a low-integrity
# checkout can prevent its children from writing to a normal user profile.
with tempfile.TemporaryDirectory() as install:
    payload = shutil.copytree(stage, Path(install) / '中文 Desktop' / 'resources' / 'server')
    shutil.copyfile(channel, payload.parent / channel.name)
    run('native BAML panic decode', [payload / 'my-agent-server.exe', '--check-baml'], cwd=install)
    run('native desktop smoke', [sys.executable, '-B', here / 'desktop_smoke.py', payload, install])
    run('native tailnet smoke', [sys.executable, '-B', here / 'tailnet_smoke.py', payload])
