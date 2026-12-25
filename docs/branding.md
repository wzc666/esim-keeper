# 品牌图标（F · Cockpit Dark Mark）

随 UI 风格 F（深色座舱）使用。

## 语义与色

- 主体：SIM 切角轮廓被一条负空间脉冲穿过——继续直译「保号 = 不死卡」。
- 背景：`#101113` 深色圆角方形，顶部极轻高光；`#2A2C31` 1px 内描边。
- 图形：`#FFFFFF → #E9E9E6` 近白；无渐变品牌色、无第二种强调色。
- 与 F 主题的 `CockpitColors.Canvas / Text / Border` 同源，图标只做黑白关系。
- 44px 下仍保留完整轮廓与脉冲缺口。

## 资产

| 用途 | 文件 |
|---|---|
| 1024 母版 | `docs/branding/logo-f-cockpit.svg` |
| 商店 512 / 1024 预览 | `docs/branding/ic_launcher_512.png` / `ic_launcher_1024.png` |
| 自适应前景 | `android/app/src/main/res/drawable-{m,h,xh,xxh,xxxh}dpi/ic_launcher_foreground.png` |
| 自适应背景 | `android/app/src/main/res/drawable/ic_launcher_background.xml` |
| 单色（Android 13+） | `android/app/src/main/res/drawable-*/ic_launcher_monochrome.png` |
| 首屏大图 | `android/app/src/main/res/drawable-xxxhdpi/ic_brand_logo.png` |
| 自适应声明 | `res/mipmap-anydpi-v26/ic_launcher{,_round}.xml`，`v33` 增加 `<monochrome>` |

## 首屏

- Android 12+ 系统启动页：`values-v31/themes.xml`，底色 `#101113`，图标 = `@mipmap/ic_launcher`。
- Compose 品牌首屏：`ui/brand/BrandSplash.kt`，112dp 图标 + 极轻径向光晕 + 应用名。
- 深色 Splash 下图标自身是黑底，靠近白脉冲与 1px 描边保持边界。

## 再生成

```bash
rsvg-convert -w 1024 -h 1024 docs/branding/logo-f-cockpit.svg -o docs/branding/ic_launcher_1024.png
rsvg-convert -w 512  -h 512  docs/branding/logo-f-cockpit.svg -o docs/branding/ic_launcher_512.png
rsvg-convert -w 448  -h 448  docs/branding/logo-f-cockpit.svg -o android/app/src/main/res/drawable-xxxhdpi/ic_brand_logo.png

for pair in "mdpi 108" "hdpi 162" "xhdpi 216" "xxhdpi 324" "xxxhdpi 432"; do
  set -- $pair
  rsvg-convert -w $2 -h $2 docs/branding/icon-f-foreground.svg -o android/app/src/main/res/drawable-$1/ic_launcher_foreground.png
  rsvg-convert -w $2 -h $2 docs/branding/icon-f-monochrome.svg -o android/app/src/main/res/drawable-$1/ic_launcher_monochrome.png
done
```
