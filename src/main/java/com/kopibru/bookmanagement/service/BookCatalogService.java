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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class BookCatalogService {

    private static final Logger log = LoggerFactory.getLogger(BookCatalogService.class);

    private final BookCopyRepository bookCopyRepository;
    private final BookDetailRepository bookDetailRepository;

    public BookCatalogService(
            BookCopyRepository bookCopyRepository,
            BookDetailRepository bookDetailRepository) {
        this.bookCopyRepository = bookCopyRepository;
        this.bookDetailRepository = bookDetailRepository;
    }

    public List<BookDto> getBooks(String statusFilter, boolean includeLibraryId) {
        log.info("Listing books statusFilter={} includeLibraryId={}", statusFilter, includeLibraryId);
        List<BookCopy> copies = findCopiesByStatusFilter(statusFilter);
        List<BookDto> books = copies.stream()
                .map(copy -> toDto(copy, copy.getBookDetail(), includeLibraryId))
                .toList();
        log.info("Listed {} books for statusFilter={}", books.size(), statusFilter);
        return books;
    }

    @Transactional(readOnly = true)
    public BookDto getBook(String bookId) {
        String id = bookId == null ? "" : bookId.trim();
        log.info("Viewing book id={}", id);
        BookCopy copy = bookCopyRepository.findByIdWithDetail(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Book copy with id '" + id + "' not found"));
        BookDto book = toDto(copy, copy.getBookDetail(), true);
        log.info("Viewed book id={} isbn={} status={}", book.getId(), book.getIsbn(), book.getStatus());
        return book;
    }

    @Transactional
    public BookDto updateBook(String bookId, UpdateBookRequest request) {
        String id = bookId == null ? "" : bookId.trim();
        if (!request.hasAnyValue()) {
            throw new IllegalArgumentException("At least one of isbn, title, or author is required");
        }
        log.info("Updating book id={}", id);

        BookCopy copy = bookCopyRepository.findByIdWithDetailForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Book copy with id '" + id + "' not found"));
        BookDetail currentDetail = copy.getBookDetail();
        String isbn = request.suppliedIsbn() != null ? request.suppliedIsbn() : currentDetail.getIsbn();
        String title = request.suppliedTitle() != null ? request.suppliedTitle() : currentDetail.getTitle();
        String author = request.suppliedAuthor() != null ? request.suppliedAuthor() : currentDetail.getAuthor();

        if (currentDetail.getIsbn().equals(isbn)) {
            currentDetail.setTitle(title);
            currentDetail.setAuthor(author);
            bookDetailRepository.save(currentDetail);
        } else {
            BookDetail target = bookDetailRepository.findById(isbn)
                    .map(existing -> reuseOrReject(existing, title, author))
                    .orElseGet(() -> bookDetailRepository.save(new BookDetail(isbn, title, author)));
            copy.setBookDetail(target);
            bookCopyRepository.save(copy);
            if (bookCopyRepository.countByBookDetail_Isbn(currentDetail.getIsbn()) == 0) {
                bookDetailRepository.delete(currentDetail);
            }
        }

        BookDto updated = toDto(copy, copy.getBookDetail(), true);
        log.info("Updated book id={} isbn={}", updated.getId(), updated.getIsbn());
        return updated;
    }

    /**
     * Deletes one copy. If no other copy still uses that ISBN, the catalog row is removed too.
     */
    @Transactional
    public void deleteBook(String bookId) {
        String id = bookId == null ? "" : bookId.trim();
        log.info("Deleting book id={}", id);
        BookCopy copy = bookCopyRepository.findByIdWithDetailForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Book copy with id '" + id + "' not found"));
        BookDetail detail = copy.getBookDetail();
        bookCopyRepository.delete(copy);
        if (bookCopyRepository.countByBookDetail_Isbn(detail.getIsbn()) == 0) {
            bookDetailRepository.delete(detail);
        }
        log.info("Deleted book id={} isbn={}", id, detail.getIsbn());
    }

    private BookDetail reuseOrReject(BookDetail existing, String title, String author) {
        if (!existing.getTitle().equals(title) || !existing.getAuthor().equals(author)) {
            throw new DuplicateBookException(
                    "ISBN '" + existing.getIsbn() + "' already exists with a different title or author");
        }
        return existing;
    }

    @Transactional
    public BookDto borrow(String bookId, BorrowRequest request) {
        log.info("Borrowing bookId={} libraryId={}", bookId, request.getLibraryId());
        BookCopy copy = bookCopyRepository.findByIdWithDetailForUpdate(bookId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Book copy with id '" + bookId + "' not found"));

        if (copy.getStatus() != BookStatus.AVAILABLE) {
            throw new BookNotAvailableException(
                    "Book copy with id '" + bookId + "' is not available");
        }

        copy.setLibraryId(request.getLibraryId());
        copy.setStatus(BookStatus.BORROWED);
        BookCopy saved = bookCopyRepository.save(copy);
        log.info("Borrowed bookId={} libraryId={}", bookId, request.getLibraryId());
        return toDto(saved, saved.getBookDetail(), true);
    }

    @Transactional
    public BookDto returnBook(String bookId, BorrowRequest request) {
        log.info("Returning bookId={} libraryId={}", bookId, request.getLibraryId());
        BookCopy copy = bookCopyRepository.findByIdWithDetailForUpdate(bookId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Book copy with id '" + bookId + "' not found"));

        if (copy.getStatus() != BookStatus.BORROWED
                || !request.getLibraryId().equals(copy.getLibraryId())) {
            throw new BookReturnException(
                    "Book copy with id '" + bookId
                            + "' is not borrowed by libraryId '" + request.getLibraryId() + "'");
        }

        copy.setLibraryId(null);
        copy.setStatus(BookStatus.AVAILABLE);
        BookCopy saved = bookCopyRepository.save(copy);
        log.info("Returned bookId={} libraryId={}", bookId, request.getLibraryId());
        return toDto(saved, saved.getBookDetail(), false);
    }

    private List<BookCopy> findCopiesByStatusFilter(String statusFilter) {
        String normalized = statusFilter == null ? "all" : statusFilter.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "all" -> bookCopyRepository.findAllWithDetail();
            case "available" -> bookCopyRepository.findAllWithDetailByStatus(BookStatus.AVAILABLE);
            case "borrowed" -> bookCopyRepository.findAllWithDetailByStatus(BookStatus.BORROWED);
            default -> throw new InvalidBookStatusException(
                    "Invalid status '" + statusFilter + "'. Allowed values: all, available, borrowed");
        };
    }

    private BookDto toDto(BookCopy copy, BookDetail detail, boolean includeLibraryId) {
        return new BookDto(
                copy.getId(),
                detail.getIsbn(),
                detail.getTitle(),
                detail.getAuthor(),
                copy.getStatus(),
                includeLibraryId ? copy.getLibraryId() : null);
    }
}
