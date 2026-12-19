import { handleApprovalBridge } from "@/lib/ai/approvalBridge";

export const runtime = "nodejs";

export function POST(request: Request) {
  return handleApprovalBridge(request, "chatgpt");
}
