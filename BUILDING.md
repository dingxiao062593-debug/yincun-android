# 构建工具链

`build.py` 使用环境变量定位工具，默认从项目旁的 `toolchain/` 读取：

```text
toolchain/
  android.jar
  android-9.jar
  ecj.jar
  d8.jar
  aapt2.exe
  aapt.exe
  zipalign.exe
  apksigner.jar
```

也可以分别设置 `XIAOCUN_TOOLCHAIN`、`XIAOCUN_ANDROID_JAR`、`XIAOCUN_ANDROID_MIN_JAR`、`XIAOCUN_ECJ_JAR`、`XIAOCUN_D8_JAR`、`XIAOCUN_AAPT2`、`XIAOCUN_AAPT`、`XIAOCUN_ZIPALIGN` 和 `XIAOCUN_APKSIGNER`。`JAVA` 默认为系统 PATH 中的 `java`。首次构建会在 `signing/` 生成本地签名密钥；不要把该目录提交到公开仓库。

构建前安装 Python Pillow：

```powershell
python -m pip install Pillow
python build.py
```
