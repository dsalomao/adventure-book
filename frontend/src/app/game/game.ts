/** What the last choice did to the player. */
export interface Consequence {
  /** Null when the book does not describe it. */
  text: string | null;
  /** Negative when health was lost, and 0 when healing found the player already at full health. */
  healthChange: number;
}

/** A game as the server shows it. It says what the player can see, and never what a choice will do. */
export interface Game {
  id: string;
  /** Whether the game belongs to no account, so that only this browser remembers it. */
  guest: boolean;
  bookId: string;
  bookTitle: string;
  health: number;
  maxHealth: number;
  moveNumber: number;
  status: 'IN_PROGRESS' | 'WON' | 'LOST';
  /** Null when the last choice did nothing to the player, and when the game has just started. */
  consequence: Consequence | null;
  /** The section the player is in. A player who died never left the one where they chose. */
  text: string;
  /** Empty when the game is over. */
  options: string[];
}
