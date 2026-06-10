package controllers

import org.scalatestplus.play.PlaySpec
import org.scalatestplus.play.guice.GuiceOneAppPerSuite
import play.api.Application
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.libs.json.Json
import play.api.test.FakeRequest
import play.api.test.Helpers._

/**
 * Boots the REAL application (Guice wiring included) with the database
 * pointed at a closed port — proving the app starts and degrades gracefully
 * without Postgres, which is exactly the laptop-without-docker dev case.
 */
class FulaxControllerSpec extends PlaySpec with GuiceOneAppPerSuite {

  override def fakeApplication(): Application =
    GuiceApplicationBuilder()
      .configure("fulala.db.url" -> "postgres://nobody:nothing@localhost:1/nope")
      .build()

  "the wired application" should {
    "boot and serve /healthz without a database" in {
      val result = route(app, FakeRequest(GET, "/healthz")).get
      status(result) mustBe OK
    }

    "answer 404 with a typed error for unknown Fulax functions" in {
      val result = route(
        app,
        FakeRequest(POST, "/fulax/call/menu:doesNotExist").withJsonBody(Json.obj())
      ).get
      status(result) mustBe NOT_FOUND
      (contentAsJson(result) \ "code").as[String] mustBe "FUNCTION_NOT_FOUND"
    }
  }
}
