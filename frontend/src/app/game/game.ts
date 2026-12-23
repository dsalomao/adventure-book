/** A game as the server shows it. It says what the player can see, and never what a choice will do. */
export interface Game {
  id: string;
  bookId: string;
  bookTitle: string;
  health: number;
  moveNumber: number;
  status: 'IN_PROGRESS' | 'WON' | 'LOST';
  text: string;
  /** Empty when the game is over. */
  options: string[];
}
