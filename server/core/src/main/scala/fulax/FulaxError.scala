package fulax

/**
 * Typed failures that cross the wire. Anything not modelled here is a bug
 * and surfaces as a 500/protocol error — clients only ever branch on `code`.
 */
sealed abstract class FulaxError(val code: String, message: String)
    extends RuntimeException(message)

object FulaxError {
  final case class TableNotFound(table: String)
      extends FulaxError("TABLE_NOT_FOUND", s"Unknown table: $table")

  final case class ColumnNotFound(table: String, field: String)
      extends FulaxError(
        "COLUMN_NOT_FOUND",
        s"Field '$field' is not a hot column of '$table' — only hot columns can be filtered/sorted"
      )

  final case class DocumentNotFound(table: String, id: String)
      extends FulaxError("DOCUMENT_NOT_FOUND", s"No document $id in $table")

  final case class UniqueViolation(table: String, detail: String)
      extends FulaxError("UNIQUE_VIOLATION", s"Unique constraint violated on $table: $detail")

  final case class FunctionNotFound(ref: String)
      extends FulaxError("FUNCTION_NOT_FOUND", s"No Fulax function registered as '$ref'")

  final case class WrongFunctionKind(ref: String, expected: String, actual: String)
      extends FulaxError(
        "WRONG_FUNCTION_KIND",
        s"'$ref' is $actual, but was invoked as $expected"
      )

  final case class Validation(message: String) extends FulaxError("VALIDATION", message)

  final case class Unauthorized(message: String = "Unauthorized")
      extends FulaxError("UNAUTHORIZED", message)
}
