import { createServerClient, type CookieOptions } from "@supabase/ssr";
import { NextResponse, type NextRequest } from "next/server";

/**
 * Pure redirect policy for middleware.
 * - Unauthenticated users on any route other than `/login` are redirected to `/login`.
 * - Authenticated users on `/login` are NEVER redirected away in middleware,
 *   because a signed-in non-admin or suspended user must stay on `/login`
 *   to see the "Admin access required" screen instead of looping `/login <-> /`.
 */
export function resolveMiddlewareRedirect(
  pathname: string,
  hasUser: boolean,
): string | null {
  const isLoginRoute = pathname === "/login" || pathname.startsWith("/login/");
  if (!hasUser && !isLoginRoute) {
    return "/login";
  }
  return null;
}

export async function middleware(request: NextRequest) {
  let response = NextResponse.next({
    request,
  });

  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;

  if (!url || !anonKey) {
    return response;
  }

  const supabase = createServerClient(url, anonKey, {
    cookies: {
      getAll() {
        return request.cookies.getAll();
      },
      setAll(
        cookiesToSet: Array<{
          name: string;
          value: string;
          options: CookieOptions;
        }>,
      ) {
        for (const { name, value } of cookiesToSet) {
          request.cookies.set(name, value);
        }
        response = NextResponse.next({
          request,
        });
        for (const { name, value, options } of cookiesToSet) {
          response.cookies.set(name, value, options);
        }
      },
    },
  });

  const {
    data: { user },
  } = await supabase.auth.getUser();

  const redirectTarget = resolveMiddlewareRedirect(
    request.nextUrl.pathname,
    Boolean(user),
  );

  if (redirectTarget) {
    const redirectUrl = request.nextUrl.clone();
    redirectUrl.pathname = redirectTarget;
    redirectUrl.search = "";
    const redirectResponse = NextResponse.redirect(redirectUrl);
    for (const cookie of response.cookies.getAll()) {
      redirectResponse.cookies.set(cookie);
    }
    return redirectResponse;
  }

  return response;
}

export const config = {
  matcher: [
    "/((?!_next/static|_next/image|favicon.ico|.*\\.(?:svg|png|jpg|jpeg|gif|webp)$).*)",
  ],
};
