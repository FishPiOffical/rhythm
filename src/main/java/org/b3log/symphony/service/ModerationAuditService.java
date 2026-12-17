package org.b3log.symphony.service;

import java.util.UUID;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.censor.ModerationPolicy.Action;
import org.b3log.symphony.censor.ModerationPolicy.Scene;
import org.b3log.symphony.censor.TextModerationSignal;
import org.b3log.symphony.repository.ModerationAuditRepository;

@Service
public class ModerationAuditService {
    @Inject private ModerationAuditRepository repository;

    public String record(final Scene scene, final TextModerationSignal signal, final Action action, final long revision,
                         final String submitterId, final String summary, final String summaryFields) {
        final String id = UUID.randomUUID().toString().replace("-", "");
        try {
            repository.record(id, scene, signal, action, revision, System.currentTimeMillis(), submitterId, summary, summaryFields);
            return id;
        } catch (final RepositoryException failure) {
            throw new IllegalStateException("无法持久化审核日志", failure);
        }
    }
}
