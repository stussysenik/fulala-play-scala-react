package fulax.scheduler

import java.time.{Instant, ZoneId, ZonedDateTime}
import java.util.concurrent.atomic.AtomicBoolean
import scala.concurrent.ExecutionContext
import scala.concurrent.duration._
import scala.util.control.NonFatal

import org.apache.pekko.actor.typed.ActorSystem
import org.slf4j.LoggerFactory

import fulax.FulaxRuntime
import play.api.libs.json.JsObject

/**
 * Registered recurring jobs — the port of Convex's `crons.ts`:
 * daily menu snapshots, exchange-rate refresh, analytics aggregation.
 *
 * A job is just "call this Fulax function on this schedule", so cron work
 * automatically gets mutation semantics: transactional, and reactive
 * (a snapshot job updating a table refreshes every subscribed dashboard).
 */
final case class CronJob(name: String, schedule: Schedule, fn: String, args: JsObject)

/** When to run. The arithmetic is pure — see [[Schedule.nextRun]] — so it is testable without time machines. */
enum Schedule {
  /** Fixed interval, first run one interval after start. */
  case Every(interval: FiniteDuration)
  /** Once a day at local wall-clock time in `zone` (restaurant time, not server time). */
  case DailyAt(hour: Int, minute: Int, zone: ZoneId)
}

object Schedule {
  def nextRun(schedule: Schedule, from: Instant): Instant = schedule match {
    case Schedule.Every(interval) => from.plusMillis(interval.toMillis)
    case Schedule.DailyAt(hour, minute, zone) =>
      val local = ZonedDateTime.ofInstant(from, zone)
      val todayAt = local.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
      val next    = if (todayAt.toInstant.isAfter(from)) todayAt else todayAt.plusDays(1)
      next.toInstant
  }
}

/**
 * Drives jobs on the Pekko scheduler (the same one Play runs on). Each job
 * re-arms itself after every run; failures are logged and the job lives on —
 * one bad snapshot must not kill tomorrow's.
 */
final class CronScheduler(runtime: FulaxRuntime, system: ActorSystem[?])(using ec: ExecutionContext) {

  private val logger  = LoggerFactory.getLogger(classOf[CronScheduler])
  private val stopped = new AtomicBoolean(false)

  def start(jobs: Seq[CronJob]): Unit = jobs.foreach(arm)

  def stop(): Unit = stopped.set(true)

  private def arm(job: CronJob): Unit =
    if (!stopped.get()) {
      val now   = Instant.now()
      val delay = math.max(1L, Schedule.nextRun(job.schedule, now).toEpochMilli - now.toEpochMilli)
      system.scheduler.scheduleOnce(
        delay.millis,
        () => {
          run(job)
          arm(job) // re-arm AFTER the run so a slow job can never overlap itself
        }
      )
      ()
    }

  private def run(job: CronJob): Unit =
    try {
      runtime.runMutation(job.fn, job.args)
      ()
    } catch {
      case NonFatal(e) => logger.warn(s"Cron job '${job.name}' (${job.fn}) failed: ${e.getMessage}")
    }
}
