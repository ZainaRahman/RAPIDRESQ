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

These monitoring containers run locally. The current Render Free Blueprint deploys the app and
PostgreSQL only; it does not deploy Grafana or Prometheus. Pushing app changes to the connected
repository can update the Render app, but the Grafana dashboard remains at the local address above.