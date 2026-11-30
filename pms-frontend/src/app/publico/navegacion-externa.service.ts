import { Injectable } from '@angular/core';

/** Aísla la redirección al checkout para poder probarla sin navegar de verdad. */
@Injectable({ providedIn: 'root' })
export class NavegacionExternaService {
  ir(url: string): void {
    window.location.assign(url);
  }
}
