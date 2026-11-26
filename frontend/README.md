# Onboarding Readiness Copilot: Angular UI

The UI is an Angular 22 app (standalone components, signals). It talks to the Spring Boot API under `/api`.

## How it is built

`./mvnw package` (or `spring-boot:run`) builds this app for you. `frontend-maven-plugin` downloads Node into `target/`,
runs `npm ci` and `npm run build`, and the output lands in `target/classes/static`. Spring Boot then serves it on the
same port as the API. You do not need Node installed to run the project.

Backend-only build (skips Node and npm): `./mvnw verify -Dskip.installnodenpm -Dskip.npm`

## Developing the UI with live reload

Needs Node 24+.

```bash
./mvnw spring-boot:run          # API on http://localhost:8080
cd frontend && npm install && npm start   # UI on http://localhost:4200, /api proxied to 8080 (proxy.conf.json)
```

## Layout

| Path | What |
| --- | --- |
| `src/app/api.ts` | API types and the HTTP service |
| `src/app/meta.store.ts` | AI mode, as-of date and display labels, loaded once from `/api/meta` |
| `src/app/app.ts` | Page chrome: top bar, AI badge, footer |
| `src/app/dashboard/` | `/`: every case, sorted by risk, with filters in the query string |
