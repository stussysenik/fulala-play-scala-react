package fulax.auth

import java.time.Instant
import scala.concurrent.ExecutionContext.Implicits.global

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import play.api.libs.json._

import fulax.{FulaxError, FulaxRuntime}
import fulax.reactive.InProcessInvalidationBus
import fulax.schema.SchemaDef
import fulax.testkit.WithDb

class AuthSpec extends AnyFunSpec with Matchers with WithDb {

  protected val schema: SchemaDef = SchemaDef(AuthModule.tables.toVector)

  private lazy val runtime = {
    // No domain modules: AuthModule is wired in by the runtime itself.
    val r = new FulaxRuntime(db, Seq.empty, new InProcessInvalidationBus)
    r.initialize()
    r
  }

  private def createMom(): Unit = tx { t =>
    if (t.query("admin_users").whereEq("email", JsString("mom@fulala.cz")).first().isEmpty)
      AuthService.createAdmin(t, "Mom@Fulala.cz", "dumplings4ever", "Mom", "owner")
  }

  describe("AuthService") {
    it("creates admins with a bcrypt hash and never returns it") {
      val pub = tx(AuthService.createAdmin(_, "chef@fulala.cz", "wok-and-roll", "Chef", "staff"))
      (pub \ "email").as[String] shouldBe "chef@fulala.cz"
      (pub \ "passwordHash").toOption shouldBe empty

      val raw = tx(_.query("admin_users").whereEq("email", JsString("chef@fulala.cz")).first()).get
      (raw \ "passwordHash").as[String] should startWith("$2") // bcrypt marker
    }

    it("logs in with correct credentials — case-insensitive email — and rejects wrong ones") {
      createMom()
      val session = tx(AuthService.login(_, "mom@fulala.cz", "dumplings4ever"))
      session shouldBe defined
      val (token, user) = session.get
      token should have length 64
      (user \ "userName").as[String] shouldBe "Mom"

      tx(AuthService.login(_, "mom@fulala.cz", "wrong-password")) shouldBe empty
      tx(AuthService.login(_, "nobody@fulala.cz", "dumplings4ever")) shouldBe empty
    }

    it("validates live sessions and rejects expired ones") {
      createMom()
      val (token, _) = tx(AuthService.login(_, "mom@fulala.cz", "dumplings4ever")).get

      val identity = tx(AuthService.validate(_, token))
      identity shouldBe defined
      identity.get.role shouldBe "owner"

      val afterExpiry = Instant.now().plusMillis(AuthService.SessionTtlMillis + 1000)
      tx(AuthService.validate(_, token, afterExpiry)) shouldBe empty
      tx(AuthService.validate(_, "not-a-token")) shouldBe empty
    }

    it("logout revokes the session immediately") {
      createMom()
      val (token, _) = tx(AuthService.login(_, "mom@fulala.cz", "dumplings4ever")).get
      tx(AuthService.logout(_, token)) shouldBe true
      tx(AuthService.validate(_, token)) shouldBe empty
      tx(AuthService.logout(_, token)) shouldBe false
    }

    it("refuses short passwords") {
      an[IllegalArgumentException] should be thrownBy
        tx(AuthService.createAdmin(_, "x@fulala.cz", "short", "X", "staff"))
    }
  }

  describe("auth functions over the runtime") {
    it("auth:login / auth:me / auth:logout round-trip") {
      tx(AuthService.createAdmin(_, "fn@fulala.cz", "function-pass", "Fn", "manager"))

      val session = runtime.runMutation(
        "auth:login",
        Json.obj("email" -> "fn@fulala.cz", "password" -> "function-pass")
      )
      val token = (session \ "token").as[String]

      val me = runtime.runQuery("auth:me", Json.obj("token" -> token))
      (me.value \ "role").as[String] shouldBe "manager"
      me.readTables should contain allOf ("admin_sessions", "admin_users")

      runtime.runMutation("auth:logout", Json.obj("token" -> token)) shouldBe JsBoolean(true)
      runtime.runQuery("auth:me", Json.obj("token" -> token)).value shouldBe JsNull
    }

    it("auth:login fails typed on bad credentials") {
      a[FulaxError.Unauthorized] should be thrownBy
        runtime.runMutation("auth:login", Json.obj("email" -> "fn@fulala.cz", "password" -> "nope"))
    }
  }
}
