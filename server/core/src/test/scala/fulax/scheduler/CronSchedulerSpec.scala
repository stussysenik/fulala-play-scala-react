package fulax.scheduler

import java.time.{Instant, ZoneId}
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.duration._

import org.apache.pekko.actor.testkit.typed.scaladsl.ActorTestKit
import org.scalatest.BeforeAndAfterAll
import org.scalatest.concurrent.Eventually
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.{Millis, Seconds, Span}
import play.api.libs.json._

import fulax.FulaxRuntime
import fulax.functions.FulaxModule
import fulax.reactive.InProcessInvalidationBus
import fulax.schema.{SchemaDef, TableDef, dsl}
import fulax.testkit.WithDb

class CronSchedulerSpec
    extends AnyFunSpec
    with Matchers
    with Eventually
    with BeforeAndAfterAll
    with WithDb {

  private val prague = ZoneId.of("Europe/Prague")

  describe("Schedule.nextRun (pure arithmetic)") {
    it("Every adds the interval") {
      val from = Instant.parse("2026-06-10T10:00:00Z")
      Schedule.nextRun(Schedule.Every(15.minutes), from) shouldBe Instant.parse("2026-06-10T10:15:00Z")
    }

    it("DailyAt picks today's slot when still ahead, tomorrow's when passed") {
      // 10:00 UTC == 12:00 in Prague (CEST, summer)
      val from = Instant.parse("2026-06-10T10:00:00Z")
      Schedule.nextRun(Schedule.DailyAt(23, 30, prague), from) shouldBe
        Instant.parse("2026-06-10T21:30:00Z") // 23:30 Prague == 21:30 UTC
      Schedule.nextRun(Schedule.DailyAt(9, 0, prague), from) shouldBe
        Instant.parse("2026-06-11T07:00:00Z") // 09:00 Prague tomorrow
    }
  }

  // ---- integration: jobs really fire and carry mutation semantics ---------

  private object SnapshotModule extends FulaxModule {
    import dsl._
    val name = "snapshots"
    val tables: Seq[TableDef] = Seq(table("daily_snapshots")(text("label")))
    val functions = Seq(
      mutation("take") { (ctx, args) =>
        ctx.db.insert("daily_snapshots", Json.obj("label" -> (args \ "label").as[String]))
      }
    )
    override val crons = Seq(
      CronJob("test-snapshot", Schedule.Every(100.millis), "snapshots:take", Json.obj("label" -> "cron"))
    )
  }

  protected val schema: SchemaDef = SchemaDef(SnapshotModule.tables.toVector)

  private val testKit = ActorTestKit("fulax-cron-spec")
  override implicit val patienceConfig: PatienceConfig =
    PatienceConfig(timeout = Span(10, Seconds), interval = Span(50, Millis))

  override def afterAll(): Unit = {
    testKit.shutdownTestKit()
    super.afterAll()
  }

  describe("CronScheduler") {
    it("fires registered jobs repeatedly and invalidations flow like any mutation") {
      val bus = new InProcessInvalidationBus
      val runtime = new FulaxRuntime(db, Seq(SnapshotModule), bus)
      runtime.initialize()

      val invalidations = new java.util.concurrent.atomic.AtomicInteger(0)
      bus.subscribe(tables => if (tables.contains("daily_snapshots")) invalidations.incrementAndGet())

      val scheduler = new CronScheduler(runtime, testKit.system)
      scheduler.start(runtime.crons)
      try {
        eventually {
          val count = tx(_.query("daily_snapshots").collect()).size
          count should be >= 2 // re-armed after each run, not a one-shot
        }
        invalidations.get() should be >= 2
      } finally scheduler.stop()
    }
  }
}
