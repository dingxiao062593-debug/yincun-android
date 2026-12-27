from pathlib import Path
import subprocess,zipfile,os
root=Path(__file__).resolve().parent.parent
tools=Path(os.environ.get('XIAOCUN_TOOLCHAIN',str(root/'toolchain')));android=Path(os.environ.get('XIAOCUN_ANDROID_JAR',str(tools/'android.jar')));android_min=Path(os.environ.get('XIAOCUN_ANDROID_MIN_JAR',str(tools/'android-9.jar')))
java=Path(os.environ.get('JAVA','java'));ecj=Path(os.environ.get('XIAOCUN_ECJ_JAR',str(tools/'ecj.jar')));d8=Path(os.environ.get('XIAOCUN_D8_JAR',str(tools/'d8.jar')));aapt2=Path(os.environ.get('XIAOCUN_AAPT2',str(tools/'aapt2.exe')));zipalign=Path(os.environ.get('XIAOCUN_ZIPALIGN',str(tools/'zipalign.exe')));apksigner=Path(os.environ.get('XIAOCUN_APKSIGNER',str(tools/'apksigner.jar')));build=root/'build/native-checks'
for p in [build/'classes',build/'dex']:p.mkdir(parents=True,exist_ok=True)
def run(*args):
    p=subprocess.run(list(map(str,args)),capture_output=True)
    if p.returncode:raise RuntimeError((p.stdout+p.stderr).decode('utf-8','replace')[-4000:])
    return p.stdout
manifest=build/'AndroidManifest.xml';manifest.write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="cn.dingxiao.videosaver.qa"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/><application android:label="Xiaocun Native Checks"/><instrumentation android:name="cn.dingxiao.videosaver.NativeChecks" android:targetPackage="cn.dingxiao.videosaver"/><instrumentation android:name="cn.dingxiao.videosaver.HelperProbe" android:targetPackage="cn.dingxiao.videosaver"/></manifest>''')
run(java,'-jar',ecj,'-1.8','-encoding','UTF-8','-proc:none','-nowarn','-bootclasspath',str(android),'-cp',root/'build/classes.jar','-d',build/'classes',*list((root/'tests/android').glob('*.java')))
jar=build/'checks.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
    for p in (build/'classes').rglob('*.class'):z.write(p,p.relative_to(build/'classes').as_posix())
run(java,'-cp',d8,'com.android.tools.r8.D8','--lib',android_min,'--lib',root/'build/classes.jar','--min-api','26','--output',build/'dex',jar)
apk=build/'unsigned.apk';run(aapt2,'link','--manifest',manifest,'-I',android,'-o',apk)
with zipfile.ZipFile(apk,'a',zipfile.ZIP_DEFLATED) as z:z.write(build/'dex/classes.dex','classes.dex')
aligned=build/'aligned.apk';run(zipalign,'-f','4',apk,aligned)
signing=Path(os.environ.get('XIAOCUN_SIGNING_DIR',str(root/'signing')));os.environ['XIAOCUN_TEST_SIGNING_PASSWORD']=(signing/'password.txt').read_text().strip()
run(java,'-jar',apksigner,'sign','--ks',signing/'xiaocun.keystore','--ks-pass','env:XIAOCUN_TEST_SIGNING_PASSWORD','--key-pass','env:XIAOCUN_TEST_SIGNING_PASSWORD','--out',build/'native-checks.apk',aligned)
print(build/'native-checks.apk')
