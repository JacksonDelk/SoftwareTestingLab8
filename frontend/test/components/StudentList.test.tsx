import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import StudentList from '../../src/components/StudentList'
import { StudentService } from '../../src/services/StudentService'

vi.mock('../../src/services/StudentService', () => ({
    StudentService: {
        getAllStudents: vi.fn(),
        addStudent: vi.fn(),
        updateStudent: vi.fn(),
        deleteStudent: vi.fn(),
    },
}))

const service = vi.mocked(StudentService)
const ada = { id: 1, name: 'Ada Lovelace', major: 'Mathematics', gpa: 3.9 }
const alan = { id: 2, name: 'Alan Turing', major: 'Computing', gpa: 4 }

async function renderWith(students = [ada, alan]) {
    service.getAllStudents.mockResolvedValue(students)
    render(<StudentList />)
    await screen.findByRole('table')
}

beforeEach(() => {
    vi.clearAllMocks()
    service.addStudent.mockResolvedValue('')
    service.updateStudent.mockResolvedValue('')
    service.deleteStudent.mockResolvedValue()
})

describe('StudentList', () => {
    it('shows a loading message until the students arrive', async () => {
        service.getAllStudents.mockReturnValue(new Promise(() => {}))
        render(<StudentList />)
        expect(screen.getByText(/Loading/)).toBeInTheDocument()
    })

    it('shows one row per student with name, major and GPA in the right columns', async () => {
        await renderWith()
        const row = document.getElementById('student-row-1')!
        expect(row).toBeInTheDocument()
        expect(document.getElementById('student-name-1')).toHaveTextContent('Ada Lovelace')
        expect(document.getElementById('student-major-1')).toHaveTextContent('Mathematics')
        expect(document.getElementById('student-gpa-1')).toHaveTextContent('3.9')
        expect(document.getElementById('student-name-2')).toHaveTextContent('Alan Turing')
    })

    it('shows an error when the students cannot be loaded', async () => {
        service.getAllStudents.mockRejectedValue(new Error('Network down'))
        render(<StudentList />)
        expect(await screen.findByText('Error: Network down')).toBeInTheDocument()
    })

    it('adds a student with a numeric GPA, reloads and clears the form', async () => {
        const user = userEvent.setup()
        await renderWith([])

        await user.type(screen.getByPlaceholderText('New Student Name'), 'Grace Hopper')
        await user.type(screen.getByPlaceholderText('New Student Major'), 'Navy')
        await user.type(screen.getByPlaceholderText('New Student GPA'), ' 3.5 ')
        service.getAllStudents.mockResolvedValue([{ id: 3, name: 'Grace Hopper', major: 'Navy', gpa: 3.5 }])
        await user.click(screen.getByRole('button', { name: 'Add Student' }))

        expect(service.addStudent).toHaveBeenCalledWith({ name: 'Grace Hopper', major: 'Navy', gpa: 3.5 })
        await waitFor(() => expect(document.getElementById('student-name-3')).toHaveTextContent('Grace Hopper'))
        expect(screen.getByPlaceholderText('New Student Name')).toHaveValue('')
        expect(screen.getByPlaceholderText('New Student GPA')).toHaveValue('')
    })

    it('deletes the student whose button was clicked, not another one', async () => {
        const user = userEvent.setup()
        await renderWith()

        const alanRow = document.getElementById('student-row-2')!
        await user.click(within(alanRow).getByRole('button', { name: 'Delete' }))

        expect(service.deleteStudent).toHaveBeenCalledWith(2)
        await waitFor(() => expect(document.getElementById('student-row-2')).not.toBeInTheDocument())
        expect(document.getElementById('student-row-1')).toBeInTheDocument()
    })

    it('edits a student and saves the new values', async () => {
        const user = userEvent.setup()
        await renderWith()

        await user.click(within(document.getElementById('student-row-1')!).getByRole('button', { name: 'Edit' }))
        const major = screen.getByPlaceholderText('Student Major')
        expect(major).toHaveValue('Mathematics')
        await user.clear(major)
        await user.type(major, 'Poetry')
        await user.click(screen.getByRole('button', { name: 'Save' }))

        expect(service.updateStudent).toHaveBeenCalledWith(1, { name: 'Ada Lovelace', major: 'Poetry', gpa: 3.9 })
        await waitFor(() => expect(screen.queryByPlaceholderText('Student Major')).not.toBeInTheDocument())
    })

    it('cancelling an edit closes the form without saving', async () => {
        const user = userEvent.setup()
        await renderWith()

        await user.click(within(document.getElementById('student-row-1')!).getByRole('button', { name: 'Edit' }))
        await user.type(screen.getByPlaceholderText('Student Name'), ' changed')
        await user.click(screen.getByRole('button', { name: 'Cancel' }))

        expect(service.updateStudent).not.toHaveBeenCalled()
        expect(screen.queryByPlaceholderText('Student Name')).not.toBeInTheDocument()
    })
})
