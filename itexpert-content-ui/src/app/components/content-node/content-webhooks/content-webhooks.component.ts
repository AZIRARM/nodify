import { Component, inject, OnInit, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { ContentNode } from '../../../modeles/ContentNode';
import { ContentNodeService } from '../../../services/ContentNodeService';
import {WebhookConfiguration} from "../../../modeles/WebhookConfiguration";

@Component({
  selector: 'app-content-webhooks',
  templateUrl: './content-webhooks.component.html',
  styleUrl: './content-webhooks.component.css',
  standalone: false
})
export class ContentWebhooksComponent implements OnInit {
  private dialogRef = inject(MatDialogRef<ContentWebhooksComponent>);
  public contentNode: ContentNode = inject(MAT_DIALOG_DATA);
  private contentNodeService = inject(ContentNodeService);

  webhooks = signal<WebhookConfiguration[]>([]);
  methods: string[] = ['POST', 'PUT', 'PATCH', 'DELETE', 'GET'];

  ngOnInit(): void {
    const existing = (this.contentNode as ContentNode & { webhooks?: WebhookConfiguration[] }).webhooks ?? [];
    this.webhooks.set(existing.map(w => ({ ...w })));
  }

  addWebhook(): void {
    this.webhooks.update(list => [
      ...list,
      {
        name: '',
        url: '',
        secret: '',
        method: 'POST',
        appName: '',
        watchData: false
      }
    ]);
  }

  removeWebhook(index: number): void {
    this.webhooks.update(list => list.filter((_, i) => i !== index));
  }

  save(): void {
    const updatedNode = {
      ...this.contentNode,
      webhooks: this.webhooks()
    };
    this.contentNodeService.save(updatedNode).subscribe({
      next: () => this.dialogRef.close(true),
      error: err => console.error(err)
    });
  }

  canSave(): boolean {
    const list = this.webhooks();
    return list.length > 0 && list.every(wh =>
      !!wh.name?.trim() &&
      !!wh.appName?.trim() &&
      !!wh.method?.trim() &&
      !!wh.url?.trim()
    );
  }

  close(): void {
    this.dialogRef.close(false);
  }

}
