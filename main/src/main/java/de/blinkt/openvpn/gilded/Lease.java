package de.blinkt.openvpn.gilded;

import de.blinkt.openvpn.VpnProfile;
import java.util.concurrent.*;

/** Lives with the tunnel even when Android discards the activity. */
public final class Lease {
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> job;
    public void watch(VpnProfile profile, Runnable disconnect) {
        if (job != null) job.cancel(true);
        if (profile.panelToken == null) return;
        job = worker.scheduleWithFixedDelay(new Runnable() {
            int failures;
            public void run() {
                try {
                    new PanelClient(profile.panelEndpoint).heartbeat(profile.panelToken);
                    failures = 0;
                } catch (PanelClient.Denied revoked) {
                    disconnect.run();
                } catch (Exception offline) {
                    if (++failures >= 3) disconnect.run();
                }
            }
        }, 60, 60, TimeUnit.SECONDS);
    }
    public void close() { worker.shutdownNow(); }
}
