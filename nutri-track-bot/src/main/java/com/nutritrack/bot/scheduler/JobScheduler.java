package com.nutritrack.bot.scheduler;

import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.SchedulerName;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.Task;
import com.nutritrack.bot.core.ChatOrderedExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The persistent, cluster-safe job scheduler: db-scheduler on the {@code nutri_bot.scheduled_tasks} table.
 * <p>
 * Every job instance is a row; it survives restarts and redeploys. Due rows are claimed with
 * {@code SELECT ... FOR UPDATE SKIP LOCKED} ("lock and fetch"), and every state change of a row checks its
 * {@code version}, so with several application instances on one database an instance is executed by exactly
 * one of them. A crashed instance's executions are detected by missed heartbeats and revived.
 * <p>
 * Jobs that message users hand their work to {@link ChatOrderedExecutor} (see {@code ReminderJobs}), so they
 * are ordered with the user's own updates. Lifecycle: starts after the context is ready (Flyway has migrated),
 * stops before the chat executor drains, so running jobs can still finish their sends.
 */
@Component
public class JobScheduler implements SmartLifecycle {

    /** Stops before the chat executor (higher phase = stopped earlier). */
    public static final int PHASE = ChatOrderedExecutor.PHASE + 512;

    private static final Logger logger = LoggerFactory.getLogger(JobScheduler.class);

    private final Scheduler scheduler;
    private final SchedulerProperties properties;
    private volatile boolean running;

    @SuppressWarnings({"unchecked", "rawtypes"})
    public JobScheduler(DataSource dataSource, List<Task<?>> tasks, SchedulerProperties properties) {
        this.properties = properties;
        // Recurring tasks are scheduled on startup (and are known tasks through that); the others are only known.
        List startTasks = new ArrayList<>();
        List<Task<?>> known = new ArrayList<>();
        for (Task<?> task : tasks) {
            if (task instanceof RecurringTask<?>) {
                startTasks.add(task);
            } else {
                known.add(task);
            }
        }
        this.scheduler = Scheduler.create(dataSource, known)
                .tableName("nutri_bot.scheduled_tasks")
                .schedulerName(new SchedulerName.Fixed(instanceName()))
                .threads(properties.threads())
                .pollingInterval(properties.pollingInterval())
                .pollUsingLockAndFetch(0.5, 1.0)
                .shutdownMaxWait(properties.shutdownMaxWait())
                .enableImmediateExecution()
                .startTasks(startTasks)
                .build();
    }

    /** Schedules, reschedules and cancels job instances (works whether or not this instance runs jobs). */
    public SchedulerClient client() {
        return scheduler;
    }

    @Override
    public void start() {
        if (!properties.enabled()) {
            logger.info("Job scheduler disabled in this instance (scheduler.enabled=false)");
            return;
        }
        scheduler.start();
        running = true;
    }

    @Override
    public void stop() {
        if (running) {
            scheduler.stop();
            running = false;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    private static String instanceName() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "nutri-track-bot";
        }
        return host + "-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
