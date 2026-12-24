import { WorkspaceShell } from "@/components/screens/workspace-shell";

export default function WorkspaceLayout({ children }: LayoutProps<"/i/[institutionId]">) {
  return <WorkspaceShell>{children}</WorkspaceShell>;
}
