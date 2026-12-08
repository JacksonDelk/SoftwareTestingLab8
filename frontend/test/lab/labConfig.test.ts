import { afterEach, describe, expect, it, vi } from 'vitest'

// labConfig reads window.LAB_CONFIG once, when it is first imported, so each test sets
// the config and then imports a fresh copy of the module.
async function loadWith(config?: Window['LAB_CONFIG']) {
    vi.resetModules()
    window.LAB_CONFIG = config
    return import('../../src/lab/labConfig')
}

afterEach(() => {
    vi.useRealTimers()
    delete window.LAB_CONFIG
})

describe('isMutant', () => {
    it('is false for every id when no mutant is configured', async () => {
        const { isMutant } = await loadWith(undefined)
        expect(isMutant('P1')).toBe(false)
    })

    it('is true only for the configured mutant', async () => {
        const { isMutant } = await loadWith({ mutant: 'P3' })
        expect(isMutant('P3')).toBe(true)
        expect(isMutant('P1')).toBe(false)
    })
})

describe('simulatedLatency', () => {
    it('waits for a time inside the configured range', async () => {
        vi.useFakeTimers()
        vi.spyOn(Math, 'random').mockReturnValue(0.5)
        const { simulatedLatency } = await loadWith({ latencyMinMs: 100, latencyMaxMs: 300 })

        let done = false
        simulatedLatency().then(() => { done = true })

        await vi.advanceTimersByTimeAsync(199)
        expect(done).toBe(false)
        await vi.advanceTimersByTimeAsync(1)
        expect(done).toBe(true)
    })

    it('treats a max below the min as the min', async () => {
        vi.useFakeTimers()
        const { simulatedLatency } = await loadWith({ latencyMinMs: 50, latencyMaxMs: 10 })

        let done = false
        simulatedLatency().then(() => { done = true })

        await vi.advanceTimersByTimeAsync(49)
        expect(done).toBe(false)
        await vi.advanceTimersByTimeAsync(1)
        expect(done).toBe(true)
    })
})

describe('apiFetch', () => {
    it('returns the response from fetch after the delay', async () => {
        const response = new Response('ok')
        const fetchMock = vi.fn().mockResolvedValue(response)
        vi.stubGlobal('fetch', fetchMock)
        const { apiFetch } = await loadWith({})

        await expect(apiFetch('/api/x', { method: 'GET' })).resolves.toBe(response)
        expect(fetchMock).toHaveBeenCalledWith('/api/x', { method: 'GET' })
        vi.unstubAllGlobals()
    })
})
