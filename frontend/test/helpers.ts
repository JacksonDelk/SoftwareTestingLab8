import { vi } from 'vitest'

/** Builds a Response like the real API would send. */
export function jsonResponse(body: unknown, status = 200): Response {
    return new Response(JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json' },
    })
}

export function textResponse(body: string, status = 200): Response {
    return new Response(body, { status })
}

/** Replaces fetch with a mock and returns it, so a test can say what each call returns. */
export function mockFetch() {
    const fetchMock = vi.fn<typeof fetch>()
    vi.stubGlobal('fetch', fetchMock)
    return fetchMock
}

/** The body that the code under test sent with a fetch call. */
export function sentBody(call: Parameters<typeof fetch>): unknown {
    return JSON.parse(String(call[1]?.body))
}
