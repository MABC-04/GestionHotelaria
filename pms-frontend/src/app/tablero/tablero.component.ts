import { Component, OnInit, computed, inject, signal } from '@angular/core';

import { Tablero, TableroService } from '../tablero.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent, TarjetaDatoComponent } from '../ui/ui';

@Component({
  selector: 'app-tablero',
  imports: [EncabezadoPaginaComponent, TarjetaDatoComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './tablero.component.html',
  styleUrl: './tablero.component.css',
})
export class TableroComponent implements OnInit {
  private readonly servicio = inject(TableroService);

  readonly cargando = signal(true);
  readonly tablero = signal<Tablero | null>(null);
  readonly error = signal<string | null>(null);

  readonly estadosLimpieza = computed(() =>
    Object.entries(this.tablero()?.porEstadoLimpieza ?? {}),
  );

  ngOnInit(): void {
    this.consultar();
  }

  consultar(): void {
    this.cargando.set(true);
    this.error.set(null);
    this.servicio.consultar().subscribe({
      next: (tablero) => {
        this.tablero.set(tablero);
        this.cargando.set(false);
      },
      error: () => {
        this.tablero.set(null);
        this.error.set('No se pudo cargar el tablero. Comprueba que el backend esté arrancado.');
        this.cargando.set(false);
      },
    });
  }
}
