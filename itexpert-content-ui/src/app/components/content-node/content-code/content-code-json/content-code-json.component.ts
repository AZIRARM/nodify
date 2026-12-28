import { AfterViewInit, Component, Input, OnInit, ViewChild } from '@angular/core';
import { MatDialogRef } from '@angular/material/dialog';
import { ContentNode } from '../../../../modeles/ContentNode';
import { CodemirrorComponent } from '@ctrl/ngx-codemirror';

@Component({
  selector: 'app-content-code-json',
  templateUrl: './content-code-json.component.html',
  styleUrl: './content-code-json.component.css',
  standalone: false
})
export class ContentCodeJsonComponent implements OnInit, AfterViewInit {
  @Input() contentNode: ContentNode;
  @Input() dialogRef: MatDialogRef<any>;

  @ViewChild(CodemirrorComponent) codeMirrorComponent!: CodemirrorComponent;

  isFullscreen: boolean = false;

  ngOnInit(): void {
    if (this.contentNode && this.contentNode.content == null) {
      this.contentNode.content = '';
    }
  }

  ngAfterViewInit(): void {
    setTimeout(() => {
      if (this.codeMirrorComponent?.codeMirror) {
        this.codeMirrorComponent.codeMirror.refresh();
      }
    }, 300);
  }

  toggleFullscreen(): void {
    this.isFullscreen = !this.isFullscreen;

    setTimeout(() => {
      if (this.codeMirrorComponent?.codeMirror) {
        this.codeMirrorComponent.codeMirror.refresh();
      }
    }, 50);
  }
}
