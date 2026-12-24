import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Icon } from '../icon';
import { Book } from '../library/book';

/** The server refuses larger files too. Checking here saves the upload. */
const MAX_FILE_KB = 512;

interface ChosenFile {
  name: string;
  content: Blob;
}

interface Refusal {
  fileName: string;
  problems: string[];
}

/** Adds a book from a JSON file. The server decides whether the book can be played. */
@Component({
  selector: 'app-add-book-page',
  imports: [Icon, RouterLink],
  templateUrl: './add-book-page.html',
  styleUrl: './add-book-page.css',
})
export class AddBookPage {
  protected readonly file = signal<ChosenFile | null>(null);
  protected readonly sending = signal(false);

  /** The book as the library lists it now, and whether it was there before. */
  protected readonly added = signal<{ book: Book; isNew: boolean } | null>(null);
  protected readonly refusal = signal<Refusal | null>(null);
  protected readonly noAnswer = signal(false);

  private readonly http = inject(HttpClient);

  protected async choose(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    if (!file) {
      return;
    }
    this.clear();
    if (file.size > MAX_FILE_KB * 1024) {
      this.refuse(file.name, [`The file is larger than ${MAX_FILE_KB} KB`]);
    } else {
      try {
        // A copy, because browsers refuse to send a file that was edited after it was chosen.
        this.file.set({ name: file.name, content: new Blob([await file.arrayBuffer()]) });
      } catch {
        this.refuse(file.name, ['The file could not be opened']);
      }
    }
    // Without this, choosing the same file again after correcting it would do nothing.
    input.value = '';
  }

  protected add(file: ChosenFile): void {
    this.sending.set(true);
    this.noAnswer.set(false);
    const headers = new HttpHeaders({ 'Content-Type': 'application/json' });
    this.http.post<Book>('/api/books', file.content, { headers, observe: 'response' }).subscribe({
      next: ({ status, body }) => {
        this.clear();
        this.added.set({ book: body!, isNew: status === 201 });
      },
      error: (error: HttpErrorResponse) => {
        if (error.status >= 400 && error.status < 500) {
          this.clear();
          this.refuse(
            file.name,
            error.error?.problems ?? [error.error?.detail ?? 'The game server refused this file'],
          );
        } else {
          // Keeps the file: sending it again is safe, because the server recognises its content.
          this.sending.set(false);
          this.noAnswer.set(true);
        }
      },
    });
  }

  private refuse(fileName: string, problems: string[]): void {
    this.refusal.set({ fileName, problems });
  }

  private clear(): void {
    this.file.set(null);
    this.sending.set(false);
    this.added.set(null);
    this.refusal.set(null);
    this.noAnswer.set(false);
  }
}
