package pe.edu.utp.icastay.ai.agent;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 04.4.3: periodic recovery of confirmations left EXECUTING by a stopped process (restart or crash between the
 * PostgreSQL commit and the MongoDB update). Decides only from the persistent idempotency key in PostgreSQL and never
 * writes reservations. Inactive while reservation writes are disabled.
 */
@Component
public class AiReservationRecovery {
    private final AiReservationAgent agent;

    public AiReservationRecovery(AiReservationAgent agent) { this.agent = agent; }

    @Scheduled(fixedDelayString = "${icastay.ai.reservation-recovery-delay:60000}",
            initialDelayString = "${icastay.ai.reservation-recovery-delay:60000}")
    public void recover() { agent.recoverStale(); }
}
