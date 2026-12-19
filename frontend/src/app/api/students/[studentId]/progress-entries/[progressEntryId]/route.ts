import { proxyJsonToBackend, requireInternalApiSession } from "@/app/api/_lib/proxy";
import type { UpdateStudentProgressEntryPayload } from "@/lib/clinical";
import {
  badRequest,
  isIntegerInRange,
  readJsonBody,
  readTrimmedString
} from "@/app/api/_lib/validation";

export async function PUT(
  request: Request,
  context: { params: Promise<{ studentId: string; progressEntryId: string }> }
) {
  const session = await requireInternalApiSession(["ADMIN", "INSTRUCTOR"], "Sessao invalida para editar evolucao.");

  if (session instanceof Response) {
    return session;
  }

  const { studentId, progressEntryId } = await context.params;

  if (!studentId.trim() || !progressEntryId.trim()) {
    return badRequest("Informe o aluno e a evolucao para edicao.");
  }

  const bodyResult = await readJsonBody(request);

  if (!bodyResult.success) {
    return bodyResult.response;
  }

  const body = bodyResult.data as Partial<Record<keyof UpdateStudentProgressEntryPayload, unknown>>;
  const instructorNotes = readTrimmedString(body.instructorNotes);
  const flexibilityScore = body.flexibilityScore;
  const strengthScore = body.strengthScore;
  const painLevel = body.painLevel;

  if (!instructorNotes) {
    return badRequest("Informe as notas do instrutor.");
  }

  if (!isIntegerInRange(flexibilityScore, 0, 100)) {
    return badRequest("Informe uma flexibilidade valida entre 0 e 100.");
  }

  if (!isIntegerInRange(strengthScore, 0, 100)) {
    return badRequest("Informe uma forca valida entre 0 e 100.");
  }

  if (!isIntegerInRange(painLevel, 0, 10)) {
    return badRequest("Informe uma dor valida entre 0 e 10.");
  }

  return proxyJsonToBackend({
    session,
    path: `/api/v1/students/${studentId}/progress-entries/${progressEntryId}`,
    method: "PUT",
    body: {
      instructorNotes,
      flexibilityScore,
      strengthScore,
      painLevel
    },
    errorMessage: "Nao foi possivel atualizar a evolucao."
  });
}
