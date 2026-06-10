package fulax.auth

import fulax.FulaxError
import fulax.functions.FulaxModule
import fulax.schema.{TableDef, dsl}
import play.api.libs.json._

/**
 * Auth as a regular Fulax module — its tables join the schema and its
 * functions are callable over the same protocol as everything else
 * (`auth:login` from the admin app's login form, etc.). The runtime wires
 * it in automatically; apps never list it.
 */
object AuthModule extends FulaxModule {
  import dsl._

  val name = "auth"

  val tables: Seq[TableDef] = Seq(
    table("admin_users")(
      text("email").uniq,
      text("user_name"),
      text("role"),
      text("password_hash")
    ),
    table("admin_sessions")(
      text("token").uniq,
      uuid("user_id"),
      timestamptz("expires_at")
    ).index("user_id")
  )

  val functions = Seq(
    mutation("login") { (ctx, args) =>
      val email    = (args \ "email").asOpt[String].getOrElse(throw FulaxError.Validation("email required"))
      val password = (args \ "password").asOpt[String].getOrElse(throw FulaxError.Validation("password required"))
      AuthService.login(ctx.db, email, password) match {
        case Some((token, user)) => Json.obj("token" -> token, "user" -> user)
        case None                => throw FulaxError.Unauthorized("Invalid email or password")
      }
    },
    mutation("logout") { (ctx, args) =>
      val token = (args \ "token").asOpt[String].getOrElse(throw FulaxError.Validation("token required"))
      JsBoolean(AuthService.logout(ctx.db, token))
    },
    query("me") { (ctx, args) =>
      (args \ "token").asOpt[String].flatMap(AuthService.validate(ctx.db, _)) match {
        case Some(Identity.Admin(userId, email, role)) =>
          Json.obj("userId" -> userId, "email" -> email, "role" -> role)
        case _ => JsNull
      }
    }
  )
}
