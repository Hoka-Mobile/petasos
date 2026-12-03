# Chat capture

Local-only snapshots of selected chat messages. Not a screenshot. Not written to the system gallery.

- Conversation menu → **Chat capture** selects every message currently on screen (including yours).
- Scroll and tap to add or remove messages, then **Save**.
- Snapshots live in the encrypted database plus app-private image files.
- Notes → **View saved chats** replays the thread like a conversation screenshot: chat or group name and profile photo at the top, 24-hour send times, bubbles, names, reactions, copied images, and Signal-style status lines (left, renamed, banned, and the rest).
- Captures are tagged with the display names of senders in the snapshot. Status lines are stored as the same display text Signal shows in the chat, not the raw update payload.
- Saved chats can be searched locally by person name or by keyword in the chat title and captured message text. Every word in the query must match. Search never leaves the phone.
- A capture can be shared as PNG or JPEG through the system share sheet. The image is rendered into app cache for that share only. It is not written to the gallery, and the capture is not stored as an image.
- Tables `petasos_chat_capture*` are backup content-blocklisted and not dropped on restore.
