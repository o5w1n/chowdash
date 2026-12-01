import type { User } from "@supabase/supabase-js";
import { redirect } from "next/navigation";
import { isAdminProfile } from "../orders";
import type { ProfileRow } from "../types";
import { createServerSupabaseClient } from "./server";

export type AdminSessionState =
  | { status: "unauthenticated"; user: null; profile: null }
  | { status: "forbidden"; user: User; profile: ProfileRow | null }
  | { status: "authenticated"; user: User; profile: ProfileRow };

export async function getAdminSessionState(): Promise<AdminSessionState> {
  const supabase = await createServerSupabaseClient();
  const {
    data: { user },
    error: userError,
  } = await supabase.auth.getUser();

  if (userError || !user) {
    return { status: "unauthenticated", user: null, profile: null };
  }

  const { data: profile, error: profileError } = await supabase
    .from("profiles")
    .select("*")
    .eq("id", user.id)
    .maybeSingle<ProfileRow>();

  if (profileError || !profile || !isAdminProfile(profile)) {
    return {
      status: "forbidden",
      user,
      profile: profile ?? null,
    };
  }

  return {
    status: "authenticated",
    user,
    profile,
  };
}

export async function requireAdminSession(): Promise<{
  user: User;
  profile: ProfileRow;
}> {
  const state = await getAdminSessionState();
  if (state.status !== "authenticated") {
    redirect("/login");
  }
  return { user: state.user, profile: state.profile };
}
