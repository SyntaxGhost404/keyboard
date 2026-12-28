#!/usr/bin/env python3
"""Small command-line build using Android SDK Build Tools (no Gradle daemon).
Set ANDROID_HOME and JAVA_HOME, then run python3 tools/build.py.
The first build downloads pinned runtime AARs and creates a private local signing key.
"""
from pathlib import Path
import subprocess, os, sys, hashlib, zipfile, secrets, shutil, urllib.request
root = Path(__file__).resolve().parents[1]
os.chdir(root)
sdk=Path(os.environ['ANDROID_HOME'])
jdk=Path(os.environ['JAVA_HOME'])/'bin'
tools=Path(os.environ.get('JORA_BT',sdk/'build-tools/36.0.0'))
platform=sdk/'platforms/android-36/android.jar'
probe='--probe' in sys.argv
out=root/'build'/('probe' if probe else 'jora')
src=root/'app/src/main'
local=root/'.local'
local.mkdir(exist_ok=True)
deps=local/'runtime'
deps.mkdir(exist_ok=True)
out.mkdir(parents=True,exist_ok=True)
if not platform.is_file():
    sys.exit('Install Android SDK Platform 36')
def run(*args):
    subprocess.run([str(x) for x in args],check=True)
def fetch():
    artifacts={
        'litert':'815ef39f7d40f579adda1c7bcb7ce090685fb286777ffd8283f33202f67da1b4',
        'litert-api':'ce5f6cc1924f0b9eb0fc339e0d3a3e6c9d041b9deb5e99f800fd6a42150f1875'}
    jars=[]
    for name,digest in artifacts.items():
        path=deps/(name+'.aar')
        if not path.exists():
            with urllib.request.urlopen('https://dl.google.com/dl/android/maven2/com/google/ai/edge/litert/'+name+'/1.4.1/'+name+'-1.4.1.aar',timeout=120)as response:
                path.write_bytes(response.read())
        if hashlib.sha256(path.read_bytes()).hexdigest()!=digest:
            sys.exit('Unexpected digest for '+name)
        with zipfile.ZipFile(path) as ar:
            jar=path.with_suffix('.jar')
            jar.write_bytes(ar.read('classes.jar'))
            jars.append(jar)
    return jars

def sign(apk):
    store=local/'jora.jks'
    passwd=local/'signing-password'
    if not store.exists():
        if not passwd.exists():
            passwd.write_text(secrets.token_urlsafe(28))
            passwd.chmod(0o600)
        run(jdk/'keytool','-genkeypair','-storetype','PKCS12','-alias','jora','-keystore',store,
            '-storepass:file',passwd,'-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=Jora Local')
        store.chmod(0o600)
    run(tools/'apksigner','sign','--ks',store,'--ks-pass','file:'+str(passwd),'--v4-signing-enabled','false',
        '--out',apk,out/'aligned.apk')
    run(tools/'apksigner','verify','--verbose',apk)
    run(tools/'zipalign','-c','-P','16','4',apk)
    print(apk, hashlib.sha256(apk.read_bytes()).hexdigest())

def assemble():
    jars=fetch()
    for folder in ('gen','classes','dex'):
        d=out/folder
        if d.exists():shutil.rmtree(d)
        d.mkdir()
    for file in ('en.lex','bn.lex','bn.ctx','en.next.tflite','encoder.tflite'):
        if not (src/'assets'/file).exists():sys.exit('Run python3 tools/prepare.py first')
    for suffix in ('tflite','tokens','tsv'):
        if not (src/'assets/tenor'/('expression.'+suffix)).exists():sys.exit('Run python3 tools/prepare_media.py first')
    run(tools/'aapt2','compile','--dir',src/'res','-o',out/'res.zip')
    manifest=(src/'AndroidManifest.xml').read_text().replace('<manifest ','<manifest package="io.jora.keyboard" ',1)
    if probe:
        manifest="""<manifest xmlns:android="http://schemas.android.com/apk/res/android"
          package="io.jora.keyboard.probe">
          <application android:extractNativeLibs="false" android:allowBackup="false"/>
          <instrumentation android:name="io.jora.keyboard.ModelProbe"
           android:targetPackage="io.jora.keyboard.probe"/>
        </manifest>"""
    (out/'AndroidManifest.xml').write_text(manifest)
    run(tools/'aapt2','link','-o',out/'resources.apk','--manifest',out/'AndroidManifest.xml','-I',platform,
        '--min-sdk-version','26','--target-sdk-version','36','--version-code','3','--version-name','1.2',
        '--java',out/'gen','-A',src/'assets','-0','lex','-0','ctx','-0','tflite',out/'res.zip')
    if '--resources' in sys.argv: return
    java=list((src/'java').rglob('*.java'))+list((out/'gen').rglob('*.java'))
    if probe:
        retain={'Writing','Keys','Suggest','Grammar','Packs','Lexicon','BanglaContext','Glide','TenorHints'}
        java=[j for j in java if j.stem in retain]+[root/'tools/tests/ModelProbe.java']
    run(jdk/'javac','-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-bootclasspath',os.pathsep.join(map(str,[tools/'core-lambda-stubs.jar',platform])),
        '-classpath',os.pathsep.join(map(str,jars)), '-d',out/'classes',*java)
    run(jdk/'jar','cf',out/'app.jar','-C',out/'classes','.')
    run(tools/'d8','--min-api','26','--release','--lib',platform,'--output',out/'dex',out/'app.jar',*jars)
    shutil.copy(out/'resources.apk',out/'binary.apk')
    with zipfile.ZipFile(out/'binary.apk','a')as apk:
        for dex in (out/'dex').glob('*.dex'):
            apk.write(dex,dex.name,compress_type=zipfile.ZIP_DEFLATED)
        with zipfile.ZipFile(deps/'litert.aar') as runtime:
            for n in runtime.namelist():
                if n.startswith('jni/') and n.endswith('.so'):
                    apk.writestr('lib/'+n[4:],runtime.read(n),compress_type=zipfile.ZIP_STORED)
            apk.writestr('META-INF/litert-LICENSE',runtime.read('LICENSE'))
    run(tools/'zipalign','-f','-P','16','4',out/'binary.apk',out/'aligned.apk')
    sign(out/('Probe.apk' if probe else 'Jora.apk'))
if __name__ == '__main__':
    assemble()

