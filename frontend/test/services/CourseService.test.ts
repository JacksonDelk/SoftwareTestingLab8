import { afterEach, describe, expect, it, vi } from 'vitest'
import { CourseService } from '../../src/services/CourseService'
import { jsonResponse, mockFetch, sentBody, textResponse } from '../helpers'

afterEach(() => vi.unstubAllGlobals())

describe('CourseService', () => {
    it('getAllCourses returns the courses', async () => {
        const courses = [{ id: 1, name: 'Testing', instructor: '2', maxSize: 10, room: 'A1', roster: [] }]
        mockFetch().mockResolvedValue(jsonResponse(courses))
        await expect(CourseService.getAllCourses()).resolves.toEqual(courses)
    })

    it('getAllCourses throws when the API fails', async () => {
        mockFetch().mockResolvedValue(textResponse('boom', 500))
        await expect(CourseService.getAllCourses()).rejects.toThrow('Failed to load courses')
    })

    it('addStudentToCourse sends the bare student id as the body', async () => {
        const fetchMock = mockFetch()
        fetchMock.mockResolvedValue(textResponse('Ada added successfully'))

        await expect(CourseService.addStudentToCourse(3, 42)).resolves.toBe('Ada added successfully')

        const call = fetchMock.mock.calls[0]
        expect(call[0]).toBe('/api/courses/addStudent/3')
        expect(call[1]?.method).toBe('PUT')
        expect(sentBody(call)).toBe(42)
    })

    it('addStudentToCourse throws the server message when the course is full', async () => {
        mockFetch().mockResolvedValue(textResponse('Course is full', 400))
        await expect(CourseService.addStudentToCourse(3, 42)).rejects.toThrow('Course is full')
    })

    it('removeStudentFromCourse PUTs to removeStudent', async () => {
        const fetchMock = mockFetch()
        fetchMock.mockResolvedValue(textResponse('{}'))

        await CourseService.removeStudentFromCourse(4, 8)

        const call = fetchMock.mock.calls[0]
        expect(call[0]).toBe('/api/courses/removeStudent/4')
        expect(sentBody(call)).toBe(8)
    })

    it('removeStudentFromCourse throws when the student is not enrolled', async () => {
        mockFetch().mockResolvedValue(textResponse('Student not in that course', 409))
        await expect(CourseService.removeStudentFromCourse(4, 8)).rejects.toThrow('Student not in that course')
    })

    it('getEnrollmentCount returns the count, or -1 on an error', async () => {
        const fetchMock = mockFetch()
        fetchMock.mockResolvedValueOnce(jsonResponse(5))
        fetchMock.mockResolvedValueOnce(jsonResponse(-1, 400))

        await expect(CourseService.getEnrollmentCount(1)).resolves.toBe(5)
        await expect(CourseService.getEnrollmentCount(999)).resolves.toBe(-1)
    })

    it('addCourse POSTs the course', async () => {
        const fetchMock = mockFetch()
        fetchMock.mockResolvedValue(textResponse('{"id":1}', 201))

        await CourseService.addCourse({ name: 'Testing', instructor: 2, maxSize: 10, room: 'A1' })

        const call = fetchMock.mock.calls[0]
        expect(call[0]).toBe('/api/courses')
        expect(call[1]?.method).toBe('POST')
        expect(sentBody(call)).toEqual({ name: 'Testing', instructor: 2, maxSize: 10, room: 'A1' })
    })

    it('updateCourse PUTs and deleteCourse DELETEs the course url', async () => {
        const fetchMock = mockFetch()
        fetchMock.mockResolvedValue(textResponse('{}'))

        await CourseService.updateCourse(6, { name: 'New' })
        await CourseService.deleteCourse(6)

        expect(fetchMock.mock.calls[0][0]).toBe('/api/courses/6')
        expect(fetchMock.mock.calls[0][1]?.method).toBe('PUT')
        expect(fetchMock).toHaveBeenLastCalledWith('/api/courses/6', { method: 'DELETE' })
    })
})
