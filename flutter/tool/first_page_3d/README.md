# 3D scenes of the website's first page

`scene3d.src.js` is the source. The website uses the built file `web/first_page/scene3d.js`, which is
committed so that a normal Flutter build needs no Node.js. After changing the source:

```bash
cd flutter/tool/first_page_3d && npm install && npm run build
```

`node_modules` and `package-lock.json` stay out of the repository.
Only the website loads these scenes. The Android app shows `lib/features/landing/landing_screen.dart`.
