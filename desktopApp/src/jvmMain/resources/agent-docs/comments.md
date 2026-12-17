# Websim Comments API

The Comments API allows users to add collaborative commenting functionality to their projects. When the comments ability is enabled, you can programatically read and create comments on the project.

This is the compliment to the native comment UI. You only need to use these APIs if you want to programatically consume or post comments.
You can use only createComment, and let users view them in the native websim comment ui, or you can use only getComments, and let users post comments in the native websim comment ui.

Comments are automatically tied to user accounts and projects. There is never a need for the user to log in, sign up, or set a username.

## Getting Project and User Information

Before making API calls, you'll need to get the current project ID and user information:

```javascript
// Get current project information
const project = await window.websim.getCurrentProject();
const projectId = project.id;
const projectTitle = project.title;

// Get current user information
const currentUser = await window.websim.getCurrentUser();
const userId = currentUser.id;
const username = currentUser.username;
const avatarUrl = currentUser.avatar_url;

// Get project owner/creator information
const projectOwner = await window.websim.getCreator();
const ownerId = projectOwner.id;
const ownerUsername = projectOwner.username;

// Check if current user is the project owner
const isOwner = userId === ownerId;
```

## Reading Comments with websim.getComments()

Use `websim.getComments()` to read the project's comments. It handles pagination for you and is the preferred way to read comments (the raw HTTP endpoints below still work).

```javascript
// First page, newest first
const page = await window.websim.getComments({ first: 20 });
for (const comment of page.comments) {
  console.log(comment.author?.username, comment.raw_content);
}

// Infinite scroll: page.next is null on the last page
let current = page;
while (current.next) {
  current = await current.next();
  render(current.comments);
}
```

**Parameters (all optional):**
- `first`: Page size (max 100)
- `after`: Cursor for pagination (prefer `page.next()`)
- `sort_by`: `"best"` for best score, default chronological (newest first)
- `only_tips`: Only tip comments (users who tipped credits). Default `false`
- `only_video`: Only comments containing a video attachment. Default `false`
- `author_id` / `author_username`: Only comments by one author (username is case-insensitive)
- `q`: Case-insensitive text search over comment content (searches the most recent ~20k comments)
- `include_count`: When `true`, `page.count` is the total number of comments matching the filters
- `include_replies`: Fetch up to N of each comment's newest replies into `comment.replies` (a page object with its own `.next()`)

**Returns a page object:**
```javascript
{
  comments: [ /* comment objects, see shape below */ ],
  count: 123,          // null unless include_count was set
  hasNextPage: true,
  endCursor: "...",
  next: async () => {...} // fetches the next page; null on the last page
}
```

Replies to one comment: `websim.getCommentReplies(commentId, params)` takes the same parameters (except `include_replies`) and returns the same page shape.

Reads are made as the signed-in viewer, so viewer-specific fields like `reactions[].me` are accurate.

```javascript
// Examples
const search = await window.websim.getComments({ q: 'high score', include_count: true });
console.log(`${search.count} matching comments`);

const fromCreator = await window.websim.getComments({ author_username: 'sean' });

const threaded = await window.websim.getComments({ first: 20, include_replies: 3 });
for (const c of threaded.comments) {
  console.log(c.raw_content, 'replies:', c.replies.comments.length);
}
```

## Raw API Endpoints

### Get Comments for a Project

**GET** `/api/v1/projects/{project_id}/comments`

Retrieve all comments for a specific project with pagination support.

**Query Parameters:**
- `first` (optional): Number of comments to fetch (default: 12, max 100)
- `last` (optional): Number of comments from the end (default: 12, max 100)
- `after` (optional): Cursor for pagination (get comments after this cursor)
- `before` (optional): Cursor for pagination (get comments before this cursor)
- `sort_by` (optional): Sort order - "best" for best score, or default chronological
- `only_tips` (optional): When set to `true`, only returns tip comments (comments where users have tipped credits to the project creator). Default: `false`
- `only_video` (optional): When set to `true`, only returns comments containing a video attachment. Default: `false`
- `author_id` / `author_username` (optional): Only comments by one author
- `q` (optional): Case-insensitive text search over comment content
- `include_count` (optional): When `true`, `meta.count` is the total matching the filters (otherwise `null`)

**Response:**
```json
{
  "comments": {
    "data": [
      {
        "comment": {
          "id": "comment_123",
          "project_id": "project_456",
          "content": {
            "type": "document",
            "children": [
              {
                "type": "paragraph",
                "children": [
                  {
                    "type": "text",
                    "text": "Great project! Love the design."
                  }
                ]
              }
            ]
          },
          "raw_content": "Great project! Love the design.",
          "created_at": "2026-01-15T10:30:00.000+00:00",
          "deleted": false,
          "author": {
            "_type": "user",
            "id": "6d8404da-e40b-466c-a4b6-9077ef3d35d1",
            "created_at": "2024-03-01T12:00:00.000+00:00",
            "username": "sean",
            "discord_id": null,
            "discord_username": null,
            "avatar_url": "https://avatars.websim.com/6d8404da-e40b-466c-a4b6-9077ef3d35d1/0katPrJ6RQL3B5i01.webp",
            "is_admin": false
          },
          "reply_count": 0,
          "parent_comment_id": null,
          "reply_to_data": null,
          "pinned": false,
          "pinned_by": null,
          "reactions": [
            {
              "emoji": { "name": "+1" },
              "user_ids": ["0c2f2c55-7a7e-4b5e-9a3b-2f5d2a8e4c11"]
            }
          ],
          "source": "comments",
          "type": "text",
          "card_data": {
            "type": "tip_comment",
            "credits_spent": 1090
          },
          "project_data": null,
          "post_presentation": { "type": "tweet" },
          "reply_score": 0
        },
        "cursor": "..."
      }
    ],
    "meta": {
      "count": 0,
      "has_next_page": true,
      "has_previous_page": false,
      "start_cursor": "...",
      "end_cursor": "...."
    }
  }
}
```

**Comments with Images:**

Comments can include images using markdown syntax. The `raw_content` field contains the markdown, while the `content` field contains the structured format:

```json
{
  "comment": {
    "id": "comment_456",
    "raw_content": "Check out this screenshot!\n\n[![](http://api.websim.com/blobs/01977f5e-68c2-7032-ace0-4ba3a1cfd67d.webp)](http://api.websim.com/blobs/01977f5e-68c2-7032-ace0-4ba3a1cfd67d.webp)",
    "content": {
      "type": "doc",
      "content": [
        {
          "type": "paragraph",
          "content": [
            { "type": "text", "text": "Check out this screenshot!" }
          ]
        },
        {
          "type": "paragraph",
          "content": [
            {
              "type": "image",
              "attrs": {
                "src": "http://api.websim.com/blobs/01977f5e-68c2-7032-ace0-4ba3a1cfd67d.webp",
                "alt": null
              }
            }
          ]
        }
      ]
    }
  }
}
```

raw_content can be rendered as html using marked, imported in the import map in the html:

<script type="importmap">
  {
    "imports": {
      "marked": "https://cdn.jsdelivr.net/npm/marked/lib/marked.esm.js",
      "dompurify": "https://cdn.jsdelivr.net/npm/dompurify/dist/purify.es.min.js"
    }
  }
</script>

Remember to use script type="module"

```html
<script type="module" src="script.js"></script>
```


const commentHtml = DOMPurify.sanitize(marked.parse(comment.raw_content));
I also recommend a max height and width for images from inside the comment.

### Tip Comments

Tip comments are special comments where users spend credits to support the project creator. When a comment includes a tip:

- The comment will have a special `tip_comment` type in its `card_data`

**Tip Comment Structure:**
```json
{
  "comment": {
    "id": "comment_789",
    "content": { /* comment content */ },
    "raw_content": "Great work! Here's a tip!",
    "card_data": {
      "type": "tip_comment",
      "credits_spent": 100
    }
  }
}
```

Use the `only_tips=true` query parameter to filter and display only tip comments, which can be useful for highlighting supporter feedback or creating a "tips" section.

### Get Comment Replies (comments may be nested)

**GET** `/api/v1/projects/{project_id}/comments/{comment_id}/replies`

Get all replies to a specific comment.

### Create Comments with websim.postComment()

**Important Note on Comment Format:**
- **Receiving comments**: Comments are returned from the API in markdown format in the `raw_content` field
- **Posting comments**: You post comments as separate plaintext content and image URLs (up to 4 images). `images` may also hold video URLs ending in `.mp4` or `.webm` (e.g. from `websim.upload(file, { transcode: true })`); they render as an inline video player with sound.

The system automatically converts your plaintext + images into markdown when storing the comment.

Use the `websim.postComment()` function to create comments and replies:

**How posting works:**
- Without `credits`: the comment posts **immediately** as the signed-in visitor and the promise resolves with `{ comment }` (the created comment). No confirmation step — do not build a separate "staging" UI, but only call postComment in response to an explicit user action (a button they understand will post a comment).
- With `credits` (a tip): the host comment composer opens prefilled so the user can confirm the credit spend themselves; the promise resolves `{}` when the composer opens, and the comment exists only once the user presses Post (listen for `comment:created`).
- Both paths require a recent user interaction with the page and a signed-in user; otherwise `{ error: string }` is returned. The one exception is a `postGrant` from a video upload (see Posting Video Comments): it stands in for the click once.
- Comments posted this way carry a small "App" badge so viewers know the project posted on the user's behalf.

```javascript
// Basic usage
window.websim.postComment({
  content: "This is my comment"
});

// Comment with images
window.websim.postComment({
  content: "Check out these screenshots!",
  images: [
    "http://api.websim.com/blobs/01977f5e-68c2-7032-ace0-4ba3a1cfd67d.webp",
    "http://api.websim.com/blobs/01977f5e-68c2-7032-ace0-4ba3a1cfd68e.webp"
  ]
});

// Reply to a comment
window.websim.postComment({
  content: "This is my reply",
  parent_comment_id: comment.id
});


// Prefill a comment with a credit tip (minimum value is 10credits, 0 and undefined are also valid)
window.websim.postComment({
  content: "Payment for one iced latte",
  credits: 100
});


// Reply with images
window.websim.postComment({
  content: "Here's my visual response",
  images: ["http://api.websim.com/blobs/01977f5e-68c2-7032-ace0-4ba3a1cfd67d.webp"],
  parent_comment_id: comment.id
});

// Post to the project's Fan art tab
window.websim.postComment({
  content: "My drawing!",
  images: [imageUrl],
  data: { type: "project_board_post", kind: "art", status: "art" }
});

// Success handling: for non-tip comments the resolved value is authoritative
const result = await window.websim.postComment({ content: "gg! high score 4200" });
if (result.error) {
  showToast(result.error); // e.g. not logged in, rate limited, comments closed
} else {
  addToList(result.comment); // the created comment, ready to render
}
// For TIP comments (credits > 0) the composer opens instead; listen for the
// 'comment:created' event to know when the user actually posted it.
```

**Fan art and board labels (`data`):** `data` is optional and may ONLY be `{ type: "project_board_post", kind?: "art" | "bug" | "feature", status?: "art" | "open" }` on a top-level post. `kind: "art", status: "art"` files the comment under the project's Fan art tab; `status: "art"` requires `kind: "art"`. Any other shape (other types, other statuses, extra keys), `data` on a reply (`parent_comment_id`), or `data` together with `credits` is rejected with `{ error }`.

### React to Comments with websim.reactToComment()

Use `websim.reactToComment()` to add or remove one emoji reaction on a comment as the signed-in visitor — including the `+1` / `-1` vote emojis the native comment UI uses for upvotes and downvotes.

```javascript
// Upvote a comment
const result = await window.websim.reactToComment({ comment_id: comment.id, emoji: '+1' });

// Downvote
await window.websim.reactToComment({ comment_id: comment.id, emoji: '-1' });

// Any standard emoji name works
await window.websim.reactToComment({ comment_id: comment.id, emoji: 'heart' });

// Retract a reaction you previously added
await window.websim.reactToComment({ comment_id: comment.id, emoji: '+1', remove: true });
```

**IMPORTANT — one click, one reaction.** Every call requires a fresh user interaction with the page and *consumes* it: after one click, exactly one `reactToComment` call succeeds, and further calls return `{ error }` until the user interacts again. So:
- Only call it directly from a click handler on a per-comment button the user understands as a vote/reaction.
- Do NOT loop over comments reacting to each — only the first call will succeed.
- Reactions cannot be batched or automated; that's by design.

**Returns:** `{ comment }` — the updated comment (its `reactions` array reflects the new counts, with `me: true` on your reaction) — or `{ error: string }` (not logged in, no fresh interaction, unknown emoji, rate limited).

```javascript
// A vote button wired correctly: the API call happens inside the click handler
upvoteButton.addEventListener('click', async () => {
  const alreadyUpvoted = comment.reactions.some(r => r.emoji.name === '+1' && r.me);
  const result = await window.websim.reactToComment({
    comment_id: comment.id,
    emoji: '+1',
    remove: alreadyUpvoted,
  });
  if (result.error) {
    showToast(result.error);
  } else {
    comment = result.comment; // re-render with updated reaction counts
  }
});
```

### Real-time Comment Events

**Event:** `comment:created`

Listen for new comments in real-time using the addEventListener API. This event is triggered whenever a new comment or reply is posted to the project.

To react to new comments on the server instead, use `room.onComment` in `server.js` (websim-backend skill).

**Event Data:**
```json
{
  "comment": {
    "id": "comment_123",
    "project_id": "project_456",
    "parent_comment_id": null,
    "created_at": "2024-01-15T10:30:00Z",
    "content": { /* structured content */ },
    "raw_content": "Comment text",
    "author": {
      "id": "user_789",
      "username": "johndoe",
      "display_name": "John Doe"
    },
    "reply_count": 0,
    "deleted": false,
    "pinned": false,
    "best_score": 0,
    "reactions": [],
    "source": "comments"
  },
  "cursor": "cursor_string_for_pagination"
}
```

**Usage:**
```javascript
window.websim.addEventListener('comment:created', (data) => {
  console.log('New comment created:', data);

  const comment = data.comment;
  const cursor = data.cursor;

  if (comment.parent_comment_id) {
    // This is a reply to an existing comment
    console.log('New reply to comment:', comment.parent_comment_id);
  } else {
    // This is a new top-level comment
    console.log('New top-level comment');
  }
});
```

## Usage Examples

### Loading Comments
```javascript
// Newest comments
const page = await window.websim.getComments({ first: 20 });

// Sorted by best score
const best = await window.websim.getComments({ sort_by: 'best' });

// Only tip comments (the tip amount is on card_data.credits_spent)
const tips = await window.websim.getComments({ only_tips: true });

// Infinite scroll with an IntersectionObserver
let currentPage = await window.websim.getComments({ first: 30 });
render(currentPage.comments);
const sentinel = document.querySelector('#load-more-sentinel');
new IntersectionObserver(async ([entry], observer) => {
  if (!entry.isIntersecting) return;
  if (!currentPage.next) return observer.disconnect();
  currentPage = await currentPage.next();
  render(currentPage.comments);
}).observe(sentinel);
```

### Searching and Filtering
```javascript
// Text search with a result count
const results = await window.websim.getComments({ q: 'bug', include_count: true });
showResultCount(results.count);

// Comments by the project creator
const creator = await window.websim.getCreator();
const creatorComments = await window.websim.getComments({ author_id: creator.id });
```

### Loading Replies
```javascript
// Inline the 3 newest replies per comment in one call
const threaded = await window.websim.getComments({ first: 20, include_replies: 3 });

// Or fetch replies for one comment (paginated the same way)
const replies = await window.websim.getCommentReplies(commentId, { first: 50 });
```

### Posting Comments with Images

**Note**: You can attach up to 4 images per comment. Images must be uploaded first using `window.websim.upload()` to get URLs.

```javascript
async function postCommentWithImages(text, imageFiles, parentId = null) {
  // Limit to maximum 4 images
  const limitedFiles = imageFiles.slice(0, 4);

  // Upload all images first
  const imageUrls = await Promise.all(
    limitedFiles.map(file => window.websim.upload(file))
  );

  // Post comment with text and image URLs (up to 4)
  window.websim.postComment({
    content: text,
    images: imageUrls,
    parent_comment_id: parentId
  });
}

```

### Posting Video Comments (with sound)

Pass `{ transcode: true }` to `websim.upload` for a video. Websim re-encodes it server-side to an H.264/AAC MP4 that plays everywhere (audio kept, capped at 60 seconds and 1920 px) and returns a URL ending in `.mp4`; put that URL in `images`. Without `transcode` the file is stored as-is (a raw `.webm` from MediaRecorder will not play on every device).

Rules for a transcoding upload (it uses a shared GPU transcoder):
- Call it **directly from a click or tap handler**. Websim checks for a real click in the last few seconds. Do the slow work (rendering, recording) BEFORE that click, so the upload starts right away.
- **One click can upload and post.** Pass `postGrant: true` too: the upload then resolves with `{ url, postGrant }`, and `postComment({ ..., postGrant })` posts without needing another click, if the comment attaches that `url` as media: in `images`, or as `![](url)` / `[![](url)](url)` markdown in `content` (a plain link or mention doesn't count). The grant works once, only in this page load (a reload drops it), for the same signed-in account, for about 5 minutes; only the upload call that started the job gets one. If it is refused (used, expired, page reloaded, video not attached), `postComment` needs a click as usual, so keep a "Post" button as the fallback. Older websim versions ignore `postGrant` and resolve a plain URL string: check `typeof result === "string"`.
- **One transcode at a time per page.** Calling it again with the same file while it runs, or within a minute after it finished (spam-clicking), returns the same URL without a second upload; a different video is refused until the first finishes. Starting the next one needs a new click, a few seconds after the last started.
- A `Blob` from `MediaRecorder` works as-is; websim names it.
- The visitor must be **signed in**; otherwise websim shows its sign-in prompt and the upload rejects.
- It is **rate limited** per user and per project (about 20 per 10 minutes per user, 30 per 10 minutes per project); the rejection message says when to retry. Always `catch` and show `e.message`.
- `transcode` on a non-video file rejects. A video `File` with no MIME type is recognised by its extension (`.webm`, `.mp4`, `.mov`, ...), so name recordings with one.

```javascript
// One "Post" button: upload the recording, then post it as Fan art.
let videoUrl = null;
postButton.onclick = async () => {
  let postGrant;
  try {
    if (!videoUrl) {
      const result = await window.websim.upload(recordedFile, {
        transcode: true,
        postGrant: true,
      });
      // Older websim: a plain URL string and no grant.
      videoUrl = typeof result === "string" ? result : result.url;
      postGrant = typeof result === "string" ? undefined : result.postGrant;
    }
  } catch (e) {
    showToast(e.message); // no click, not signed in, rate limited, or failed
    return;
  }
  const result = await window.websim.postComment({
    content: "Check out my run!",
    images: [videoUrl],
    data: { type: "project_board_post", kind: "art", status: "art" },
    postGrant, // undefined: this click is spent, so the user taps Post again
  });
  if (result.error) showToast(result.error); // tap Post again to retry
};
```

The import map and script type module are important!