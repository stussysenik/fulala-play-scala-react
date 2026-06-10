package controllers

import org.scalatestplus.play.PlaySpec
import play.api.test.FakeRequest
import play.api.test.Helpers._

class HealthControllerSpec extends PlaySpec {

  "HealthController" should {
    "answer /healthz with status ok" in {
      val controller = new HealthController(stubControllerComponents())
      val result     = controller.healthz.apply(FakeRequest(GET, "/healthz"))

      status(result) mustBe OK
      (contentAsJson(result) \ "status").as[String] mustBe "ok"
    }
  }
}
