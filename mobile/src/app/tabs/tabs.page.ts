import { Component, computed, EnvironmentInjector, inject, signal } from '@angular/core';
import { IonTabs, IonTabBar, IonTabButton, IonIcon, IonLabel } from '@ionic/angular';
import { addIcons } from 'ionicons';
import { camera, cameraOutline, cube, cubeOutline, personCircle, personCircleOutline } from 'ionicons/icons';

@Component({
  selector: 'app-tabs',
  templateUrl: 'tabs.page.html',
  styleUrls: ['tabs.page.scss'],
  imports: [IonTabs, IonTabBar, IonTabButton, IonIcon, IonLabel],
})
export class TabsPage {
  public environmentInjector = inject(EnvironmentInjector);

  readonly tabs = [
    { id: 'tab1', label: 'Scanner', icon: 'camera' },
    { id: 'tab2', label: 'Mes pièces', icon: 'cube' },
    { id: 'tab3', label: 'Profil', icon: 'person-circle' },
  ];

  active = signal('tab1');
  index = computed(() => Math.max(0, this.tabs.findIndex(t => t.id === this.active())));

  constructor() {
    addIcons({ camera, cameraOutline, cube, cubeOutline, personCircle, personCircleOutline });
  }
}