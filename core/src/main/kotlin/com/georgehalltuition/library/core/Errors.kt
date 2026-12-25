package com.georgehalltuition.library.core

import java.io.IOException

/** Anything the library refused. Lost connections stay ordinary [IOException]s. */
sealed class LibraryException(message: String) : Exception(message)

/** `{ "error": code, "message": text }`. */
class ApiException(val status: Int, val code: String, message: String) : LibraryException(message) {
    val isAccountDisabled get() = status == 403 && code == "account_disabled"
    val isAppReadingNotAllowed get() = status == 403 && code == "app_reading_not_allowed"

    /** Asking for this book's file was refused: this person may not have it any more. */
    val meansBookGone get() = status == 404 || (status == 403 && code == "forbidden")
}

/** The refresh token was refused; the person has to sign in again. */
class SessionEndedException :
    LibraryException("Your session has ended. Please sign in again.")

/** This build's client ID is not on the library's approved list. */
class AppNotApprovedException(serverMessage: String? = null) :
    LibraryException(
        "This version of the app isn’t approved to connect to George Hall Library." +
            serverMessage?.takeIf { it.isNotBlank() }?.let { "\n\n$it" }.orEmpty(),
    )

class InvalidResponseException :
    LibraryException("The library sent a response this app didn’t understand.")

class StorageException :
    LibraryException("The book couldn’t be saved. Check that this device has enough free space.")

/** The short-lived file link failed. Says nothing about whether the person may read the book. */
class DownloadException : IOException("The book couldn’t be downloaded. Please try again.")

/** Text that is safe to show. Never exposes raw exception text, which can contain links. */
fun Throwable.userMessage(): String = when (this) {
    is LibraryException -> message?.takeIf { it.isNotBlank() } ?: "The library couldn’t complete that request."
    is DownloadException -> message!!
    is IOException -> "You’re offline, or the library can’t be reached. Check your connection and try again."
    is OutOfMemoryError -> "This book is too large to open on this device."
    else -> "Something went wrong. Please try again."
}
