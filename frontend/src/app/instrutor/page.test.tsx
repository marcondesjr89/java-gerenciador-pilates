import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import InstructorPage from "@/app/instrutor/page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({
    replace: vi.fn(),
    refresh: vi.fn()
  })
}));

vi.mock("@/lib/auth", () => ({
  requireInstructorSession: vi.fn().mockResolvedValue({
    userId: "inst-1",
    fullName: "Instrutor Teste",
    email: "instrutor@studio.local",
    role: "INSTRUCTOR",
    token: "jwt-token"
  })
}));

vi.mock("@/app/instrutor/load-instructor-page", () => ({
  loadInstructorPage: vi.fn().mockResolvedValue({
    selectedDate: "2026-12-19",
    dateNavigation: {
      previousDate: "2026-12-18",
      todayDate: "2026-12-19",
      nextDate: "2026-12-20"
    },
    instructorSlots: [],
    totalStudents: 0,
    selectedSlot: null,
    selectedSlotBookings: [],
    selectedBooking: null,
    careQueue: [],
    selectedBookingNavigation: {
      selectedIndex: -1,
      previous: null,
      next: null
    },
    dayOperationalSummary: {
      activeAlertsCount: 0,
      pendingProgressCount: 0,
      completedProgressCount: 0,
      completionPercentage: 0,
      nextPendingProgress: null,
      priorityQueue: []
    },
    slotOperationalSummaries: {},
    bookingOperationalSummaries: {},
    alertSummary: {
      alerts: [],
      generalObservations: "Sem observacoes gerais registradas.",
      hasActiveAlerts: false
    },
    latestEntrySummary: null,
    progressEntryDraft: null,
    nextSlot: null
  })
}));

describe("InstructorPage", () => {
  it("renderiza botao de sair no cabecalho do instrutor", async () => {
    const jsx = await InstructorPage({});
    render(jsx);

    expect(screen.getByRole("button", { name: /sair/i })).toBeInTheDocument();
  });
});
