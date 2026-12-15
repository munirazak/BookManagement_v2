package com.kopibru.bookmanagement.service;

import com.kopibru.bookmanagement.dto.BookDto;
import com.kopibru.bookmanagement.dto.BorrowRequest;
import com.kopibru.bookmanagement.dto.UpdateBookRequest;
import com.kopibru.bookmanagement.exception.BookNotAvailableException;
import com.kopibru.bookmanagement.exception.BookReturnException;
import com.kopibru.bookmanagement.exception.DuplicateBookException;
import com.kopibru.bookmanagement.exception.InvalidBookStatusException;
import com.kopibru.bookmanagement.exception.ResourceNotFoundException;
import com.kopibru.bookmanagement.model.BookCopy;
import com.kopibru.bookmanagement.model.BookDetail;
import com.kopibru.bookmanagement.model.BookStatus;
import com.kopibru.bookmanagement.repository.BookCopyRepository;
import com.kopibru.bookmanagement.repository.BookDetailRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookCatalogServiceTest {

    @Mock
    private BookCopyRepository bookCopyRepository;

    @Mock
    private BookDetailRepository bookDetailRepository;

    @InjectMocks
    private BookCatalogService bookCatalogService;

    @Test
    void getBooks_hidesLibraryIdByDefault() {
        BookDetail detail = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.BORROWED);
        copy.setLibraryId("LIB-001");
        when(bookCopyRepository.findAllWithDetail()).thenReturn(List.of(copy));

        List<BookDto> result = bookCatalogService.getBooks("all", false);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getLibraryId()).isNull();
    }

    @Test
    void getBook_returnsCopyAndDetail() {
        BookDetail detail = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.BORROWED);
        copy.setLibraryId("LIB-001");
        when(bookCopyRepository.findByIdWithDetail("BOOK-001")).thenReturn(Optional.of(copy));

        BookDto result = bookCatalogService.getBook("BOOK-001");

        assertThat(result.getId()).isEqualTo("BOOK-001");
        assertThat(result.getIsbn()).isEqualTo("978-1");
        assertThat(result.getTitle()).isEqualTo("Title");
        assertThat(result.getAuthor()).isEqualTo("Author");
        assertThat(result.getStatus()).isEqualTo(BookStatus.BORROWED);
        assertThat(result.getLibraryId()).isEqualTo("LIB-001");
    }

    @Test
    void updateBook_updatesTitleAndAuthorForSameIsbn() {
        BookDetail detail = new BookDetail("978-1", "Old Title", "Old Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.AVAILABLE);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));

        BookDto result = bookCatalogService.updateBook(
                "BOOK-001", new UpdateBookRequest("978-1", "New Title", "New Author"));

        assertThat(result.getTitle()).isEqualTo("New Title");
        assertThat(result.getAuthor()).isEqualTo("New Author");
        assertThat(result.getIsbn()).isEqualTo("978-1");
        assertThat(detail.getTitle()).isEqualTo("New Title");
        verify(bookDetailRepository).save(detail);
        verify(bookCopyRepository, never()).save(copy);
    }

    @Test
    void updateBook_updatesOnlyTitle() {
        BookDetail detail = new BookDetail("978-1", "Old Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.AVAILABLE);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));
        UpdateBookRequest request = new UpdateBookRequest();
        request.setTitle("New Title");

        BookDto result = bookCatalogService.updateBook("BOOK-001", request);

        assertThat(result.getIsbn()).isEqualTo("978-1");
        assertThat(result.getTitle()).isEqualTo("New Title");
        assertThat(result.getAuthor()).isEqualTo("Author");
    }

    @Test
    void updateBook_rejectsWhenNoFieldsProvided() {
        assertThatThrownBy(() -> bookCatalogService.updateBook("BOOK-001", new UpdateBookRequest()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("At least one");
    }

    @Test
    void updateBook_movesCopyWhenIsbnChanges() {
        BookDetail current = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", current, BookStatus.AVAILABLE);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));
        when(bookDetailRepository.findById("978-2")).thenReturn(Optional.empty());
        when(bookDetailRepository.save(org.mockito.ArgumentMatchers.any(BookDetail.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(bookCopyRepository.countByBookDetail_Isbn("978-1")).thenReturn(0L);

        BookDto result = bookCatalogService.updateBook(
                "BOOK-001", new UpdateBookRequest("978-2", "Title", "Author"));

        assertThat(result.getIsbn()).isEqualTo("978-2");
        verify(bookCopyRepository).save(copy);
        verify(bookDetailRepository).delete(current);
    }

    @Test
    void updateBook_rejectsIsbnOwnedByDifferentTitle() {
        BookDetail current = new BookDetail("978-1", "Title", "Author");
        BookDetail other = new BookDetail("978-2", "Other", "Someone");
        BookCopy copy = new BookCopy("BOOK-001", current, BookStatus.AVAILABLE);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));
        when(bookDetailRepository.findById("978-2")).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> bookCatalogService.updateBook(
                "BOOK-001", new UpdateBookRequest("978-2", "Title", "Author")))
                .isInstanceOf(DuplicateBookException.class);
    }

    @Test
    void deleteBook_removesCopyAndDetailWhenLastCopy() {
        BookDetail detail = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.AVAILABLE);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));
        when(bookCopyRepository.countByBookDetail_Isbn("978-1")).thenReturn(0L);

        bookCatalogService.deleteBook("BOOK-001");

        verify(bookCopyRepository).delete(copy);
        verify(bookDetailRepository).delete(detail);
    }

    @Test
    void deleteBook_keepsDetailWhenOtherCopiesRemain() {
        BookDetail detail = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.AVAILABLE);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));
        when(bookCopyRepository.countByBookDetail_Isbn("978-1")).thenReturn(1L);

        bookCatalogService.deleteBook("BOOK-001");

        verify(bookCopyRepository).delete(copy);
        verify(bookDetailRepository, never()).delete(detail);
    }

    @Test
    void deleteBook_throwsWhenMissing() {
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookCatalogService.deleteBook("BOOK-404"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("BOOK-404");
        verify(bookCopyRepository, never()).delete(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void getBook_throwsWhenMissing() {
        when(bookCopyRepository.findByIdWithDetail("BOOK-404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookCatalogService.getBook("BOOK-404"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("BOOK-404");
    }

    @Test
    void getBooks_throwsForInvalidStatus() {
        assertThatThrownBy(() -> bookCatalogService.getBooks("missing", false))
                .isInstanceOf(InvalidBookStatusException.class);
    }

    @Test
    void borrow_succeedsWhenAvailable() {
        BookDetail detail = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.AVAILABLE);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));
        when(bookCopyRepository.save(copy)).thenAnswer(invocation -> invocation.getArgument(0));

        BookDto result = bookCatalogService.borrow("BOOK-001", new BorrowRequest("LIB-001"));

        assertThat(result.getStatus()).isEqualTo(BookStatus.BORROWED);
        assertThat(result.getLibraryId()).isEqualTo("LIB-001");
    }

    @Test
    void borrow_throwsWhenMissing() {
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookCatalogService.borrow("BOOK-001", new BorrowRequest("LIB-001")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void borrow_throwsWhenNotAvailable() {
        BookDetail detail = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.BORROWED);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));

        assertThatThrownBy(() -> bookCatalogService.borrow("BOOK-001", new BorrowRequest("LIB-001")))
                .isInstanceOf(BookNotAvailableException.class);
    }

    @Test
    void returnBook_succeedsWhenBorrowedBySameBorrower() {
        BookDetail detail = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.BORROWED);
        copy.setLibraryId("LIB-001");
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));
        when(bookCopyRepository.save(copy)).thenAnswer(invocation -> invocation.getArgument(0));

        BookDto result = bookCatalogService.returnBook("BOOK-001", new BorrowRequest("LIB-001"));

        assertThat(result.getStatus()).isEqualTo(BookStatus.AVAILABLE);
        assertThat(result.getLibraryId()).isNull();
    }

    @Test
    void returnBook_throwsWhenNotBorrowedByBorrower() {
        BookDetail detail = new BookDetail("978-1", "Title", "Author");
        BookCopy copy = new BookCopy("BOOK-001", detail, BookStatus.AVAILABLE);
        when(bookCopyRepository.findByIdWithDetailForUpdate("BOOK-001")).thenReturn(Optional.of(copy));

        assertThatThrownBy(() -> bookCatalogService.returnBook("BOOK-001", new BorrowRequest("LIB-001")))
                .isInstanceOf(BookReturnException.class);
    }
}
