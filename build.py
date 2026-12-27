from pathlib import Path
import subprocess,zipfile,hashlib,json,os,secrets
import xml.etree.ElementTree as ET
from PIL import Image,ImageDraw

ROOT=Path(__file__).resolve().parent
MANIFEST=ET.parse(ROOT/'AndroidManifest.xml').getroot()
ANDROID_NS='{http://schemas.android.com/apk/res/android}'
VERSION=MANIFEST.attrib[ANDROID_NS+'versionName']
VERSION_CODE=int(MANIFEST.attrib[ANDROID_NS+'versionCode'])
TOOLS=Path(os.environ.get('XIAOCUN_TOOLCHAIN', str(ROOT/'toolchain')))
ANDROID=Path(os.environ.get('XIAOCUN_ANDROID_JAR', str(TOOLS/'android.jar')))
ANDROID_MIN=Path(os.environ.get('XIAOCUN_ANDROID_MIN_JAR', str(TOOLS/'android-9.jar')))
ECJ=Path(os.environ.get('XIAOCUN_ECJ_JAR', str(TOOLS/'ecj.jar')))
D8=Path(os.environ.get('XIAOCUN_D8_JAR', str(TOOLS/'d8.jar')))
AAPT2=Path(os.environ.get('XIAOCUN_AAPT2', str(TOOLS/'aapt2.exe')))
ZIPALIGN=Path(os.environ.get('XIAOCUN_ZIPALIGN', str(TOOLS/'zipalign.exe')))
APKSIGNER=Path(os.environ.get('XIAOCUN_APKSIGNER', str(TOOLS/'apksigner.jar')))
AAPT=Path(os.environ.get('XIAOCUN_AAPT', str(TOOLS/'aapt.exe')))
JAVA=Path(os.environ.get('JAVA', 'java'))
BUILD=ROOT/'build';DIST=ROOT/'dist';QA=ROOT/'qa';SIGN=Path(os.environ.get('XIAOCUN_SIGNING_DIR', str(ROOT/'signing')))
for p in [BUILD/'classes',BUILD/'dex',DIST,QA,SIGN,ROOT/'res/drawable']:p.mkdir(parents=True,exist_ok=True)

def run(*args,capture=False):
    r=subprocess.run([str(a) for a in args],cwd=ROOT,capture_output=True)
    if r.returncode:
        print((r.stdout+r.stderr).decode('utf-8','replace')[-6500:])
        raise RuntimeError('Tool failed: '+str(args[0]))
    return r.stdout if capture else None

def icon():
    im=Image.new('RGB',(768,768),'#f4f6fd');d=ImageDraw.Draw(im)
    d.rounded_rectangle((44,44,724,724),radius=174,fill='#4162e7')
    d.rounded_rectangle((221,179,547,599),radius=32,outline='white',width=25)
    d.rectangle((304,157,464,206),fill='#4162e7');d.rounded_rectangle((316,141,452,198),radius=12,outline='white',width=23)
    d.line([(384,275),(384,461)],fill='white',width=27)
    d.line([(317,398),(384,465),(452,398)],fill='white',width=27)
    im.resize((192,192),Image.Resampling.LANCZOS).save(ROOT/'res/drawable/icon.png')
    im.resize((384,384),Image.Resampling.LANCZOS).save(QA/'icon.png')

icon()
sources=list((ROOT/'src').glob('*.java'))
run(JAVA,'-Xmx1024m','-jar',ECJ,'-1.8','-encoding','UTF-8','-proc:none','-nowarn','-bootclasspath',str(ANDROID),'-d',BUILD/'classes',*sources)
classes=BUILD/'classes.jar'
with zipfile.ZipFile(classes,'w',zipfile.ZIP_DEFLATED) as z:
    for p in (BUILD/'classes').rglob('*.class'):z.write(p,p.relative_to(BUILD/'classes').as_posix())
run(JAVA,'-Xmx1024m','-cp',D8,'com.android.tools.r8.D8','--lib',ANDROID_MIN,'--min-api','26','--output',BUILD/'dex',classes)
unsigned=BUILD/'unsigned.apk'
run(AAPT2,'compile','--dir',ROOT/'res','-o',BUILD/'resources.zip')
run(AAPT2,'link','--manifest',ROOT/'AndroidManifest.xml','-A',ROOT/'assets','-I',ANDROID,'-o',unsigned,BUILD/'resources.zip')
with zipfile.ZipFile(unsigned,'a',zipfile.ZIP_DEFLATED) as z:
    for p in (BUILD/'dex').glob('*.dex'):z.write(p,p.name)
aligned=BUILD/'aligned.apk';run(ZIPALIGN,'-f','4',unsigned,aligned)
key=SIGN/'xiaocun.keystore';pw=SIGN/'password.txt'
if not key.exists():
    if not pw.exists():pw.write_text(secrets.token_urlsafe(32),encoding='ascii')
    run(JAVA.with_name('keytool.exe'),'-genkeypair','-keystore',key,'-storepass:file',pw,'-keypass:file',pw,'-alias','xiaocun','-keyalg','RSA','-keysize','2048','-validity','36500','-dname','CN=Ding Xiao, OU=Personal, O=Xiaocun, C=CN')
if not pw.exists():raise RuntimeError('Signing password missing; do not replace the existing key.')
out=DIST/('Yincun-v'+VERSION+'.apk')
os.environ['XIAOCUN_SIGNING_PASSWORD']=pw.read_text(encoding='ascii').strip()
run(JAVA,'-jar',APKSIGNER,'sign','--ks',key,'--ks-pass','env:XIAOCUN_SIGNING_PASSWORD','--key-pass','env:XIAOCUN_SIGNING_PASSWORD','--out',out,aligned)
verify=run(JAVA,'-jar',APKSIGNER,'verify','--verbose','--print-certs',out,capture=True);(QA/'apk-signature.txt').write_bytes(verify)
(QA/'apk-badging.txt').write_bytes(run(AAPT,'dump','badging',out,capture=True))
run(ZIPALIGN,'-c','-v','4',out,capture=True)
with zipfile.ZipFile(out) as z:
    assert z.testzip() is None
    assert 'classes.dex' in z.namelist()
    for p in (ROOT/'assets').iterdir():assert z.read('assets/'+p.name)==p.read_bytes()
    html=z.read('assets/index.html').decode();assert '丁啸' in html and 'https://b23.tv/pAfdDuL' in html
info={'file':str(out),'bytes':out.stat().st_size,'sha256':hashlib.sha256(out.read_bytes()).hexdigest(),'package':'cn.dingxiao.videosaver','version':VERSION,'versionCode':VERSION_CODE,'appName':'音存','minSdk':26,'targetSdk':35,'author':'丁啸','bilibili':'https://b23.tv/pAfdDuL','signed':True,'aligned':True,'assetParity':True,'physicalDeviceTested':False}
(QA/'apk-validation.json').write_text(json.dumps(info,ensure_ascii=False,indent=2),encoding='utf-8')
(DIST/'SHA256.txt').write_text(info['sha256']+'  '+out.name+'\n',encoding='utf-8')
print(json.dumps(info,ensure_ascii=False,indent=2))
