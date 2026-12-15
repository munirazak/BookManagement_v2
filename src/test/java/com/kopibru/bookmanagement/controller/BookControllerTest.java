package com.kopibru.bookmanagement.controller;

import com.kopibru.bookmanagement.dto.BookDto;
import com.kopibru.bookmanagement.dto.BookImportResult;
import com.kopibru.bookmanagement.dto.BorrowRequest;
import com.kopibru.bookmanagement.dto.UpdateBookRequest;
import com.kopibru.bookmanagement.exception.GlobalExceptionHandler;
import com.kopibru.bookmanagement.exception.ResourceNotFoundException;
import com.kopibru.bookmanagement.model.BookStatus;
import com.kopibru.bookmanagement.service.BookCatalogService;
import com.kopibru.bookmanagement.service.BookRegistrationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class BookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private BookRegistrationService bookRegistrationService;

    @MockBean
    private BookCatalogService bookCatalogService;

    @Test
    void registerBook_returnsCreated() throws Exception {
        BookDto book = new BookDto("BOOK-001", "978-1", "Title", "Author", BookStatus.AVAILABLE, null);
        when(bookRegistrationService.register(any(BookDto.class))).thenReturn(book);

        mockMvc.perform(post("/api/books")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(book)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("BOOK-001"));
    }

    @Test
    void getBooks_returnsOk() throws Exception {
        when(bookCatalogService.getBooks(eq("available"), anyBoolean())).thenReturn(List.of(
                new BookDto("BOOK-001", "978-1", "Title", "Author", BookStatus.AVAILABLE, null)));

        mockMvc.perform(get("/api/books").param("status", "available"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("AVAILABLE"));
    }

    @Test
    void getBook_returnsCopyAndDetail() throws Exception {
        when(bookCatalogService.getBook("BOOK-001")).thenReturn(
                new BookDto("BOOK-001", "978-1", "Title", "Author", BookStatus.BORROWED, "LIB-001"));

        mockMvc.perform(get("/api/books/BOOK-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("BOOK-001"))
                .andExpect(jsonPath("$.isbn").value("978-1"))
                .andExpect(jsonPath("$.title").value("Title"))
                .andExpect(jsonPath("$.author").value("Author"))
                .andExpect(jsonPath("$.status").value("BORROWED"))
                .andExpect(jsonPath("$.libraryId").value("LIB-001"));
    }

    @Test
    void getBook_returnsNotFound() throws Exception {
        when(bookCatalogService.getBook("BOOK-404"))
                .thenThrow(new ResourceNotFoundException("Book copy with id 'BOOK-404' not found"));

        mockMvc.perform(get("/api/books/BOOK-404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Book copy with id 'BOOK-404' not found"));
    }

    @Test
    void updateBook_returnsUpdatedDetail() throws Exception {
        when(bookCatalogService.updateBook(eq("BOOK-001"), any(UpdateBookRequest.class))).thenReturn(
                new BookDto("BOOK-001", "978-2", "New Title", "New Author", BookStatus.AVAILABLE, null));

        mockMvc.perform(put("/api/books/BOOK-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateBookRequest("978-2", "New Title", "New Author"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isbn").value("978-2"))
                .andExpect(jsonPath("$.title").value("New Title"))
                .andExpect(jsonPath("$.author").value("New Author"));
    }

    @Test
    void deleteBook_returnsNoContent() throws Exception {
        mockMvc.perform(delete("/api/books/BOOK-001"))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteBook_returnsNotFound() throws Exception {
        doThrow(new ResourceNotFoundException("Book copy with id 'BOOK-404' not found"))
                .when(bookCatalogService).deleteBook("BOOK-404");

        mockMvc.perform(delete("/api/books/BOOK-404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Book copy with id 'BOOK-404' not found"));
    }

    @Test
    void borrowBook_returnsOk() throws Exception {
        BorrowRequest request = new BorrowRequest("LIB-001");
        BookDto response = new BookDto(
                "BOOK-001", "978-1", "Title", "Author", BookStatus.BORROWED, "LIB-001");
        when(bookCatalogService.borrow(eq("BOOK-001"), any(BorrowRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/books/BOOK-001/borrow")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.libraryId").value("LIB-001"));
    }

    @Test
    void returnBook_returnsOk() throws Exception {
        BorrowRequest request = new BorrowRequest("LIB-001");
        BookDto response = new BookDto(
                "BOOK-001", "978-1", "Title", "Author", BookStatus.AVAILABLE, null);
        when(bookCatalogService.returnBook(eq("BOOK-001"), any(BorrowRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/books/BOOK-001/return")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    @Test
    void importFromFile_returnsCreated() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "books.txt", "text/plain", "BOOK-001|978-1|Title|Author".getBytes());
        when(bookRegistrationService.readBooksFromFile(any())).thenReturn(new BookImportResult(
                List.of(new BookDto("BOOK-001", "978-1", "Title", "Author", BookStatus.AVAILABLE, null)),
                List.of("Book copy with id 'BOOK-002' already exists")));

        mockMvc.perform(multipart("/api/books/from-file").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.registered[0].id").value("BOOK-001"))
                .andExpect(jsonPath("$.errors[0]").value("Book copy with id 'BOOK-002' already exists"));
    }
}
