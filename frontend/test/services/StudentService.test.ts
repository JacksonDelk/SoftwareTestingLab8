import { afterEach, describe, expect, it, vi } from 'vitest'
import { StudentService } from '../../src/services/StudentService'
import { jsonResponse, mockFetch, sentBody, textResponse } from '../helpers'

afterEach(() => vi.unstubAllGlobals())

describe('StudentService', () => {
    it('getAllStudents GETs /api/students and returns the list', async () => {
        const fetchMock = mockFetch()
        const students = [{ id: 1, name: 'Ada', major: 'Math', gpa: 3.9 }]
        fetchMock.mockResolvedValue(jsonResponse(students))

        await expect(StudentService.getAllStudents()).resolves.toEqual(students)
        expect(fetchMock.mock.calls[0][0]).toBe('/api/students')
    })

    it('createStudent POSTs the student as JSON', async () => {
        const fetchMock = mockFetch()
        fetchMock.mockResolvedValue(jsonResponse({ message: 'Ada added successfully', id: 7 }))

        const result = await StudentService.createStudent({ name: 'Ada', major: 'Math', gpa: 3.9 })

        expect(result.message).toBe('Ada added successfully')
        const call = fetchMock.mock.calls[0]
        expect(call[0]).toBe('/api/students')
        expect(call[1]?.method).toBe('POST')
        expect(sentBody(call)).toEqual({ name: 'Ada', major: 'Math', gpa: 3.9 })
    })

    it('addStudent returns the raw response text', async () => {
        mockFetch().mockResolvedValue(textResponse('{"id":3}'))
        await expect(StudentService.addStudent({ name: 'Bo' })).resolves.toBe('{"id":3}')
    })

    it('updateStudent PUTs to the student url', async () => {
        const fetchMock = mockFetch()
        fetchMock.mockResolvedValue(textResponse('updated'))

        await StudentService.updateStudent(5, { name: 'Cy', major: 'Art', gpa: 2.5 })

        const call = fetchMock.mock.calls[0]
        expect(call[0]).toBe('/api/students/5')
        expect(call[1]?.method).toBe('PUT')
        expect(sentBody(call)).toEqual({ name: 'Cy', major: 'Art', gpa: 2.5 })
    })

    it('deleteStudent sends DELETE to the student url', async () => {
        const fetchMock = mockFetch()
        fetchMock.mockResolvedValue(textResponse('', 200))

        await StudentService.deleteStudent(9)

        expect(fetchMock).toHaveBeenCalledWith('/api/students/9', { method: 'DELETE' })
    })
})
