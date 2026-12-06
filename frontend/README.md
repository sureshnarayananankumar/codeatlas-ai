# CodeAtlas AI — frontend

Angular 22 + Angular Material 3 single-page app (standalone components, signals, zoneless, hash routing for static hosting).

```bash
npm ci
npm start                 # http://localhost:4200 ; API URL comes from public/config.json
npm run test:ci           # Vitest unit tests
npx playwright test       # e2e against the production build with a mocked API
```

`public/config.json` (`{"apiUrl": "..."}`) is read at start-up, so one build can target any backend. CI rewrites it for GitHub Pages.
