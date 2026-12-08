import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import CourseList from '../../src/components/CourseList'
import { CourseService } from '../../src/services/CourseService'
import { StudentService } from '../../src/services/StudentService'

vi.mock('../../src/services/CourseService', () => ({
    CourseService: {
        getAllCourses: vi.fn(),
        addStudentToCourse: vi.fn(),
        removeStudentFromCourse: vi.fn(),
        getEnrollmentCount: vi.fn(),
        addCourse: vi.fn(),
        updateCourse: vi.fn(),
        deleteCourse: vi.fn(),
    },
}))
vi.mock('../../src/services/StudentService', () => ({
    StudentService: { getAllStudents: vi.fn() },
}))

const courses = vi.mocked(CourseService)
const students = vi.mocked(StudentService)

const testing = { id: 10, name: 'Software Testing', instructor: '7', maxSize: 30, room: 'MCS 201', roster: ['Ada Lovelace'] }
const design = { id: 11, name: 'Design', instructor: '8', maxSize: 2, room: 'MCS 105', roster: [] as string[] }
const ada = { id: 1, name: 'Ada Lovelace', major: 'Math', gpa: 3.9 }
const alan = { id: 2, name: 'Alan Turing', major: 'CS', gpa: 4 }

async function renderPage() {
    render(<CourseList />)
    await screen.findByRole('table')
}

const row = (id: number) => document.getElementById(`course-row-${id}`)!

beforeEach(() => {
    vi.clearAllMocks()
    courses.getAllCourses.mockResolvedValue([testing, design])
    students.getAllStudents.mockResolvedValue([ada, alan])
    courses.addCourse.mockResolvedValue('')
    courses.updateCourse.mockResolvedValue('')
    courses.deleteCourse.mockResolvedValue()
    courses.addStudentToCourse.mockResolvedValue('added')
    courses.removeStudentFromCourse.mockResolvedValue('removed')
    vi.spyOn(window, 'alert').mockImplementation(() => {})
    vi.spyOn(console, 'error').mockImplementation(() => {})
})

describe('CourseList', () => {
    it('shows each course with its details and enrolled count', async () => {
        await renderPage()
        expect(document.getElementById('course-name-10')).toHaveTextContent('Software Testing')
        expect(document.getElementById('course-instructor-10')).toHaveTextContent('7')
        expect(document.getElementById('course-max-size-10')).toHaveTextContent('30')
        expect(document.getElementById('course-room-10')).toHaveTextContent('MCS 201')
        expect(document.getElementById('course-roster-10')).toHaveTextContent('1')
        expect(document.getElementById('course-roster-11')).toHaveTextContent('0')
        expect(within(row(10)).getByRole('cell', { name: 'Ada Lovelace' })).toBeInTheDocument()
    })

    it('shows an error when the courses cannot be loaded', async () => {
        courses.getAllCourses.mockRejectedValue(new Error('Failed to load courses'))
        render(<CourseList />)
        expect(await screen.findByText('Error: Failed to load courses')).toBeInTheDocument()
    })

    it('adds a course with numeric instructor and size, then clears the form', async () => {
        const user = userEvent.setup()
        await renderPage()

        await user.type(screen.getByPlaceholderText('New Course Name'), 'Compilers')
        await user.type(screen.getByPlaceholderText('Instructor ID Number'), '12')
        await user.type(screen.getByPlaceholderText('MaxSize'), '25')
        await user.type(screen.getByPlaceholderText('Room'), 'B2')
        await user.click(screen.getByRole('button', { name: 'Add Course' }))

        expect(courses.addCourse).toHaveBeenCalledWith(
            { name: 'Compilers', instructor: 12, maxSize: 25, room: 'B2', roster: undefined })
        await waitFor(() => expect(screen.getByPlaceholderText('New Course Name')).toHaveValue(''))
        expect(screen.getByPlaceholderText('Room')).toHaveValue('')
    })

    it('enrolls the selected student in the course of that row', async () => {
        const user = userEvent.setup()
        await renderPage()

        await user.selectOptions(within(row(11)).getByRole('combobox'), '2')
        await user.click(within(row(11)).getByRole('button', { name: 'Add Student' }))

        expect(courses.addStudentToCourse).toHaveBeenCalledWith(11, 2)
        await waitFor(() => expect(courses.getAllCourses).toHaveBeenCalledTimes(2))
    })

    it('asks for a student when none is selected', async () => {
        const user = userEvent.setup()
        await renderPage()

        await user.click(within(row(10)).getByRole('button', { name: 'Add Student' }))

        expect(window.alert).toHaveBeenCalledWith('Please select a student first.')
        expect(courses.addStudentToCourse).not.toHaveBeenCalled()
    })

    it('logs, and does not crash, when enrolling fails', async () => {
        const user = userEvent.setup()
        courses.addStudentToCourse.mockRejectedValue(new Error('Course is full'))
        await renderPage()

        await user.selectOptions(within(row(11)).getByRole('combobox'), '1')
        await user.click(within(row(11)).getByRole('button', { name: 'Add Student' }))

        await waitFor(() => expect(console.error).toHaveBeenCalled())
        expect(row(11)).toBeInTheDocument()
    })

    it('deletes only the course whose button was clicked', async () => {
        const user = userEvent.setup()
        await renderPage()

        await user.click(within(row(11)).getByRole('button', { name: 'Delete' }))

        expect(courses.deleteCourse).toHaveBeenCalledWith(11)
        await waitFor(() => expect(document.getElementById('course-row-11')).not.toBeInTheDocument())
        expect(row(10)).toBeInTheDocument()
    })

    it('edits a course and saves numeric fields', async () => {
        const user = userEvent.setup()
        await renderPage()

        await user.click(within(row(10)).getByRole('button', { name: 'Edit' }))
        const size = screen.getByPlaceholderText('Max Size')
        expect(size).toHaveValue('30')
        await user.clear(size)
        await user.type(size, '40')
        await user.click(screen.getByRole('button', { name: 'Save' }))

        expect(courses.updateCourse).toHaveBeenCalledWith(10,
            { name: 'Software Testing', instructor: 7, maxSize: 40, room: 'MCS 201' })
        await waitFor(() => expect(screen.queryByPlaceholderText('Max Size')).not.toBeInTheDocument())
    })

    it('cancelling an edit closes the form without saving', async () => {
        const user = userEvent.setup()
        await renderPage()

        await user.click(within(row(10)).getByRole('button', { name: 'Edit' }))
        await user.click(screen.getByRole('button', { name: 'Cancel' }))

        expect(courses.updateCourse).not.toHaveBeenCalled()
        expect(screen.queryByPlaceholderText('Course Name')).not.toBeInTheDocument()
    })

    it('removes an enrolled student, offering only students on the roster', async () => {
        const user = userEvent.setup()
        await renderPage()

        await user.click(within(row(10)).getByRole('button', { name: 'Edit' }))
        const select = document.getElementById('remove-student-select') as HTMLSelectElement
        const offered = Array.from(select.options).map(o => o.textContent)
        expect(offered).toEqual(['Remove a Student', 'Ada Lovelace'])

        await user.selectOptions(select, '1')
        await user.click(screen.getByRole('button', { name: 'Remove Student' }))

        expect(courses.removeStudentFromCourse).toHaveBeenCalledWith(10, 1)
        await waitFor(() => expect(courses.getAllCourses).toHaveBeenCalledTimes(2))
    })

    it('asks for a student before removing', async () => {
        const user = userEvent.setup()
        await renderPage()

        await user.click(within(row(10)).getByRole('button', { name: 'Edit' }))
        await user.click(screen.getByRole('button', { name: 'Remove Student' }))

        expect(window.alert).toHaveBeenCalledWith('Please select a student to remove.')
        expect(courses.removeStudentFromCourse).not.toHaveBeenCalled()
    })
})
