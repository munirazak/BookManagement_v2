package com.kopibru.bookmanagement.dto;

import jakarta.validation.constraints.Size;

public class UpdateBookRequest {

    @Size(max = 20, message = "isbn must be at most 20 characters")
    private String isbn;

    @Size(max = 255, message = "title must be at most 255 characters")
    private String title;

    @Size(max = 255, message = "author must be at most 255 characters")
    private String author;

    public UpdateBookRequest() {
    }

    public UpdateBookRequest(String isbn, String title, String author) {
        this.isbn = isbn;
        this.title = title;
        this.author = author;
    }

    public String getIsbn() {
        return isbn;
    }

    public void setIsbn(String isbn) {
        this.isbn = isbn;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getAuthor() {
        return author;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    public boolean hasAnyValue() {
        return suppliedIsbn() != null || suppliedTitle() != null || suppliedAuthor() != null;
    }

    public String suppliedIsbn() {
        return blankToNull(isbn);
    }

    public String suppliedTitle() {
        return blankToNull(title);
    }

    public String suppliedAuthor() {
        return blankToNull(author);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
