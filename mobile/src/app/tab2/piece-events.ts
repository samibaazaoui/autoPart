import { Subject } from 'rxjs';

// prévient la liste qu'une pièce vient d'être ajoutée
export const pieceSaved = new Subject<void>();