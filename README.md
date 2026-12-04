# RAPIDRESQ

## Local monitoring

Start the app and monitoring stack with:

```powershell
docker compose up --build -d
```

Open Grafana at `http://localhost:3000` and choose the **RAPIDRESQ Live Monitoring** dashboard.
The default local login is `admin` / `rapidresq-local`; override it with
`GRAFANA_ADMIN_USER` and `GRAFANA_ADMIN_PASSWORD` in `.env`. Prometheus is available at
`http://localhost:9090`.

The active-user panel counts unique browser sessions that send a heartbeat while the app page is
visible. A session is considered inactive after 90 seconds without a heartbeat; multiple tabs in
the same browser session count once. CPU is the Java process's share of available CPU capacity,
and memory is JVM heap use as a percentage of its maximum.

## Remote monitoring with Grafana Cloud

The Render Blueprint keeps the RAPIDRESQ app on Render and uses Grafana Cloud's hosted
Prometheus-compatible metrics service. Grafana Cloud's Metrics Endpoint integration scrapes the
app's Prometheus endpoint; no Grafana or Prometheus container needs to be deployed on Render.

1. In Render, set `PROMETHEUS_SCRAPE_TOKEN` to a long, random secret. The Blueprint exposes
   `/actuator/prometheus` only when `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` is
   `health,info,prometheus`; the endpoint rejects requests without the matching Bearer token.
   Never commit the token or put it in this repository.
2. Deploy the updated app. The metrics URL is
   `https://rapidresq-hbmn.onrender.com/actuator/prometheus`.
3. In Grafana Cloud, add the **Metrics Endpoint** integration with that URL, choose **Bearer**
   authentication, and enter the same token. Test and save the scrape job.
4. Import `monitoring/grafana/cloud/rapidresq-dashboard-import.json` into Grafana Cloud and map
   the **Prometheus** input to the data source created by the Metrics Endpoint integration.

The Render Free service can sleep or restart, which can create gaps in the remote metrics history.
The active-session gauge is held in app memory, so a restart resets it; it counts browser sessions,
not verified unique people. Grafana Cloud is separate from the local Grafana at `localhost:3000`.