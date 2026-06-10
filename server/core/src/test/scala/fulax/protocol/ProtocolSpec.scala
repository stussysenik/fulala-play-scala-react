package fulax.protocol

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import play.api.libs.json._

import fulax.FulaxError
import fulax.protocol.Protocol._

class ProtocolSpec extends AnyFunSpec with Matchers {

  describe("client message decoding") {
    it("decodes every message type") {
      readClient(Json.obj("type" -> "subscribe", "subId" -> "s1", "fn" -> "menu:list")) shouldBe
        Right(Subscribe("s1", "menu:list", Json.obj()))
      readClient(Json.obj("type" -> "unsubscribe", "subId" -> "s1")) shouldBe Right(Unsubscribe("s1"))
      readClient(
        Json.obj("type" -> "mutation", "requestId" -> "r1", "fn" -> "menu:add", "args" -> Json.obj("a" -> 1))
      ) shouldBe Right(Mutation("r1", "menu:add", Json.obj("a" -> 1)))
      readClient(Json.obj("type" -> "action", "requestId" -> "r2", "fn" -> "pay:start")) shouldBe
        Right(Action("r2", "pay:start", Json.obj()))
      readClient(Json.obj("type" -> "ping")) shouldBe Right(Ping)
    }

    it("rejects unknown types and missing fields with readable errors") {
      readClient(Json.obj("type" -> "hack")).isLeft shouldBe true
      readClient(Json.obj("type" -> "subscribe")).isLeft shouldBe true
    }
  }

  describe("server message encoding") {
    it("encodes data, errors and pong") {
      writeServer(Data("s1", Json.arr(1))) shouldBe
        Json.obj("type" -> "data", "subId" -> "s1", "value" -> Json.arr(1))
      writeServer(Pong) shouldBe Json.obj("type" -> "pong")
      (writeServer(errorOf("r1", FulaxError.Validation("nope"))) \ "code").as[String] shouldBe "VALIDATION"
      (writeServer(subErrorOf("s1", new RuntimeException("x"))) \ "code").as[String] shouldBe "INTERNAL"
    }
  }
}
