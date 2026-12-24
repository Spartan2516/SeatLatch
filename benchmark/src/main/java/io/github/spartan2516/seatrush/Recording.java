package io.github.spartan2516.seatrush;

import io.github.spartan2516.seatrush.LoadClient.Burst;
import io.github.spartan2516.seatrush.LoadClient.Sample;
import java.util.ArrayList;
import java.util.List;

/** The measured timing of every request, which the demo site uses to replay a run. */
record Recording(String recordedAt, String machine, int capacity, List<Rush> unsafe, List<Rush> safe) {

    record Rush(int round, double wallMs, long enrollmentsInDatabase, List<Request> requests) {

        static Rush of(int round, Burst burst, long enrollmentsInDatabase) {
            List<Request> requests = new ArrayList<>();
            for (int i = 0; i < burst.samples().size(); i++) {
                Sample sample = burst.samples().get(i);
                double sentAtMs = (sample.sentAtNanos() - burst.releasedAtNanos()) / 1e6;
                requests.add(new Request(i + 1, sample.instance(), sample.status(),
                        microseconds(sentAtMs), microseconds(sentAtMs + sample.latencyMs())));
            }
            return new Rush(round, microseconds(burst.wallMs()), enrollmentsInDatabase, List.copyOf(requests));
        }

        private static double microseconds(double milliseconds) {
            return Math.round(milliseconds * 1000) / 1000.0;
        }
    }

    /** @param sentMs and answeredMs are measured from the moment all requests were released */
    record Request(int student, String instance, int status, double sentMs, double answeredMs) {
    }
}
