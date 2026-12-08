package com.baarsch_bytes.studentRegDemo.controller;

import com.baarsch_bytes.studentRegDemo.dto.StudentRequest;
import com.baarsch_bytes.studentRegDemo.dto.StudentResponse;
import com.baarsch_bytes.studentRegDemo.exception.GlobalExceptionHandler;
import com.baarsch_bytes.studentRegDemo.exception.NullStudentException;
import com.baarsch_bytes.studentRegDemo.model.Student;
import com.baarsch_bytes.studentRegDemo.service.StudentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tests the HTTP layer only: the service is a mock, and no server or database is started. */
@ExtendWith(MockitoExtension.class)
class StudentControllerTest {

    @Mock
    StudentService service;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new StudentController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static StudentResponse response(long id, String name) {
        StudentResponse r = new StudentResponse();
        r.setId(id);
        r.setName(name);
        r.setMajor("Math");
        r.setGpa(3.9);
        r.setCourses(Set.of());
        return r;
    }

    private static Student saved(long id, String name) {
        Student s = new Student(name, "Math", 3.9);
        s.setId(id);
        return s;
    }

    @Test
    void listReturnsEveryStudentAsJson() throws Exception {
        when(service.findAll(null)).thenReturn(List.of(response(1, "Ada"), response(2, "Alan")));

        mvc.perform(get("/api/students"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Ada"));
    }

    @Test
    void listPassesTheMajorFilterThrough() throws Exception {
        when(service.findAll("CS")).thenReturn(List.of());
        mvc.perform(get("/api/students").param("major", "CS")).andExpect(status().isOk());
        verify(service).findAll("CS");
    }

    @Test
    void getReturnsOneStudent() throws Exception {
        when(service.findById(1)).thenReturn(response(1, "Ada"));
        mvc.perform(get("/api/students/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.major").value("Math"));
    }

    @Test
    void createReturnsTheNewIdAndAMessage() throws Exception {
        when(service.create(any(StudentRequest.class))).thenReturn(saved(7, "Ada"));

        mvc.perform(post("/api/students").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ada\",\"major\":\"Math\",\"gpa\":3.9}"))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.message").value("Ada added successfully"));
    }

    @Test
    void createRejectsAMissingNameWithTheFieldError() throws Exception {
        mvc.perform(post("/api/students").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"major\":\"Math\",\"gpa\":3.0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.name").value("Name is required"));
        verify(service, never()).create(any());
    }

    @Test
    void createRejectsAGpaAboveFour() throws Exception {
        mvc.perform(post("/api/students").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ada\",\"major\":\"Math\",\"gpa\":4.5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.gpa").value("No GPAs above 4.0 allowed"));
    }

    @Test
    void malformedJsonIsABadRequestWithAnErrorBody() throws Exception {
        mvc.perform(post("/api/students").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/students"));
    }

    @Test
    @Tag("defect")
    @DisplayName("F-08: creating a student answers 201 Created with a Location header")
    void createAnswersCreated() throws Exception {
        when(service.create(any(StudentRequest.class))).thenReturn(saved(7, "Ada"));

        mvc.perform(post("/api/students").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ada\",\"major\":\"Math\",\"gpa\":3.9}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"));
    }

    @Test
    void updateReturnsAMessage() throws Exception {
        when(service.update(eq(1L), any(StudentRequest.class))).thenReturn(saved(1, "Ada King"));

        mvc.perform(put("/api/students/1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ada King\",\"major\":\"Math\",\"gpa\":3.9}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Ada King updated successfully"));
    }

    @Test
    void updateOfAnUnknownStudentIsNotFound() throws Exception {
        when(service.update(eq(99L), any(StudentRequest.class))).thenThrow(new NullStudentException());

        mvc.perform(put("/api/students/99").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"major\":\"Y\",\"gpa\":1.0}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("No such student exists."));
    }

    @Test
    void deleteAnswersOkOrNotFound() throws Exception {
        when(service.delete(1)).thenReturn(true);
        when(service.delete(99)).thenReturn(false);

        mvc.perform(delete("/api/students/1")).andExpect(status().isOk());
        mvc.perform(delete("/api/students/99")).andExpect(status().isNotFound());
    }

    @Test
    void studentCoursesIsNotImplementedYet() throws Exception {
        mvc.perform(get("/api/students/1/courses")).andExpect(status().isNotImplemented());
    }

    @Test
    void exportReturnsCsv() throws Exception {
        when(service.exportCsv()).thenReturn("id,name\n1,Ada\n");
        mvc.perform(get("/api/students/export"))
                .andExpect(status().isOk())
                .andExpect(content().string("id,name\n1,Ada\n"));
    }

    @Test
    void anUnexpectedErrorIsA500WithoutDetails() throws Exception {
        when(service.findAll(null)).thenThrow(new IllegalStateException("database exploded"));
        mvc.perform(get("/api/students"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));
    }
}
