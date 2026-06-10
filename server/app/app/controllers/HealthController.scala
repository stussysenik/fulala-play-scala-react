package controllers

import javax.inject.{Inject, Singleton}
import play.api.libs.json.Json
import play.api.mvc.{AbstractController, Action, AnyContent, ControllerComponents}

/**
 * Liveness probe. Deliberately dependency-free: it must answer even when
 * the database is down, so orchestrators can tell "process dead" apart
 * from "process up but degraded" (the latter gets its own readiness
 * endpoint once Fulax owns a connection pool).
 */
@Singleton
class HealthController @Inject() (cc: ControllerComponents) extends AbstractController(cc) {

  def healthz: Action[AnyContent] = Action {
    Ok(Json.obj("status" -> "ok"))
  }
}
