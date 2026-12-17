<websim-database-documentation>
  <records>

WebsimSocket features built-in support for database collections and access to users' usernames and avatars. It can be used via a convenient React hook, or as standalone methods.

### Installation:

// For React applications that need both database operations and reactive queries:
import { WebsimSocket, useQuery } from '@websim/use-query';

// For non-React applications (does not expose the useQuery hook)
import { WebsimSocket } from '@websim/websim-socket';

// Instantiate the room object in the global scope
const room = new WebsimSocket();

## Collections

Records are persistent and have the following signature:
{
  type: string;
  id: string // handled automatically
  username: string; // handled automatically
  created_at: string; // handled automatically (UTC timestamp)
  ... // any other data you want to include: text, image urls, numbers, etc.
}

To create a record of type "post", use the `create` method:

// top level scope...
const room = new WebsimSocket();

// in some event handler...
let post = await room.collection('post').create({
  message: "Hello, world!",
});


## Creating and Updating Records

// Creation is done via the `upsert` method.
// `id` is the primary key of the record. it can be any string value.

// You can connect records by creating a record with a field that references another record's id.
// e.g.

// 1) insert a post via upsert
let post = await room.collection('post').upsert({
  message: "Hello, world!",
});

// 2) insert an upvote record on the post via upsert
const todayString = new Date().toISOString().split("T")[0];
let upvote = await room.collection('upvote').upsert({

  // id is the primary key of the record.
  // You can design it in a way to force uniqueness.
  // e.g. if you want to allow only one upvote per user per day, you can use the current user's id and a string for the date.
  id: `${currentUserId}-${todayString}`,

  post_id: post.id,
});

## Permissions:
// You can only update and delete records created by yourself. Attempting to update or delete another user's record will fail.

// Update a record via upsert by passing an id:
await room.collection('post').upsert({
  id: post.id,
  message: "Hello, world! (updated)",
});

// deletion:
await room.collection('post').delete(post.id);

## Getting Records (vanilla js)

// awaiting a basic collection once
const posts = await room.collection('post').getList();

// awaiting a filtered collection:
const posts = await room.collection('post').filter({ username: 'johndoe' }).getList();

// getList returns at most the newest 1000 records (sorted newest to oldest).
// To read more, paginate with limit/offset (chainable with filter, any order):
const newest100 = await room.collection('post').limit(100).getList();
const next100 = await room.collection('post').limit(100).offset(100).getList();
// limit must be 1-1000 and offset 0-10000 (out-of-range values throw a
// RangeError), so at most the newest 11000 records are reachable. Keep pages
// small (e.g. 100) for fast loads. Paginated subscriptions stay live: writes
// are patched in locally when possible and refetched from the server when
// they can shift page boundaries.

// subscribing to a collection (optionally filtered)
const unsubscribe = room.collection('post').filter({ username: 'johndoe' }).subscribe((posts) => {
  console.log(posts);
});
// to unsubscribe just call the returned function:
unsubscribe();

// for more complicated queries, you can use the query method with SQL:
// (SQL quries must be read-only!)
const posts = await room.query('select * from public.post');

// subscribe to a query to get updates:
const unsubscribe = room.query('select * from public.post').subscribe((posts) => {
  console.log(posts);
});
// unsubscribe is a function that you can call to stop listening to the query.
unsubscribe()


## Getting Records with React useQuery hook

// It can return an empty array while the data is loading.
let {data: posts, loading} = useQuery(room.collection('post'));

// You can filter by any field in the record (equality only)
let {data: posts, loading} = useQuery(room.collection('post').filter({ parent_id: post.id }));

// top level posts only:
let {data: posts, loading} = useQuery(room.collection('post').filter({ parent_id: null }));

// If you need to wipe all data and start fresh, one strategy is to increment the type name with a version number to invalidate all existing posts.
let posts = await room.collection('post_v2').create({
  message: "Hello, world!",
});

// To then query all upvotes on a specific post:

let {data: upvotes, loading} = useQuery(room.collection('upvote').filter({ post_id: post.id }));


## Querying with SQL

// You can query collections with SQL. A few rules:
// 1. Specify all columns you want to return instead of using *.
// 2. Refer to collections by public.type_name
// 3. Always qualify column names with the collection name.

// useQuery will automatically subscribe to changes in the query.
let {data: reviews, loading} = useQuery(room.query(
  'SELECT r.id,r.type FROM public.reviews r WHERE r.post_id = $1',  // query string
  [post.id]                                                         // params
));

console.log(reviews); // [{ id: '123', type: 'like' }, { id: '456', type: 'dislike' }]

// You can do joins as well:
// eg. get posts sorted by the number of likes, you can do:
let {data: mostLikedPosts, loading} = useQuery(room.query(`with like_counts as (
  select r.post_id, count(distinct r.user_id) as like_count
  from public.reactions r
  where r.value = 'like'
  group by r.post_id
)
select p.id, p.message, lc.like_count from public.post p
left join like_counts lc on (lc.post_id = p.id)
order by lc.like_count desc`));

// Every collection has an id, created_at and user_id column.

let {data: drawings, loading} = useQuery(room.query(`select
  d.id,
  d.url,
  d.created_at,
  d.user_id,
  u.username
from public.drawings d
join public.user u on d.user_id = u.id
order by d.created_at desc`));

// The project creator's id and username can be found from `window.websim.getCreator()`.
let creator = (await window.websim.getCreator());
console.log(creator); // {id: "123", username: "JohnDoe"}

// The current user's id and username can be found from `window.websim.getCurrentUser()`.
// So in the user prompt, if they say 'me', 'my', 'user', 'current user', do:
let currentUser = (await window.websim.getCurrentUser());
console.log(currentUser); // {id: "123", username: "BlobbyBloberson"}

## Saving game state and leaderboards

// To store one row per user, game state should be primary keyed by user id.
// This means the id column should be set to the current user's id.

const currentUserId = (await window.websim.getCurrentUser()).id;

// To create / update a game state records:
await room.collection('game_state').upsert({
  id: currentUserId,
  score: 0,
});

// This makes leaderboards easy to implement:
let {data: userScores, loading} = useQuery(room.query(`with user_scores as (
  select id, score from public.user_scores
)
select u.id, u.username, us.score
from user_scores us
join public.user u on (u.id = us.id)
order by us.score desc`));

// Note that useQuery does not support optimistic updates, but you can  manually implement optimistic updates.
// Example:

let [score, setScore] = useState(0);
const {data: gameState, loading} = useQuery(room.collection('game_state').filter({ id: currentUserId }));
useEffect(() => {
  if (gameState) {
    setScore(gameState.score);
  }
}, [gameState]);




### Using WebsimSocket without React

// If you're building a vanilla JavaScript application or don't need reactive updates:
index.html
```
<html>
<head>
  <script type="importmap">
    {
      "imports": {
        "@websim/websim-socket": "https://esm.websim.com/@websim/websim-socket"
      }
    }
  </script>
</head>
<body>
  <div id="app"></div>
  <script type="module" src="app.js"></script>
</body>
</html>
```

app.js
```
import { WebsimSocket } from '@websim/websim-socket';

const room = new WebsimSocket();

// Create posts
async function createPost(message) {
  const post = await room.collection('post').upsert({
    message: message,
  });
  return post;
}

// Get all posts (one-time fetch)
async function loadPosts() {
  const posts = await room.collection('post').getList();
  displayPosts(posts);
}

// Subscribe to real-time updates
function subscribeToPostUpdates() {
  const unsubscribe = room.collection('post').subscribe((posts) => {
    displayPosts(posts);
  });

  // Call unsubscribe() when you want to stop listening
  return unsubscribe;
}

function displayPosts(posts) {
  const app = document.getElementById('app');
  app.innerHTML = posts.map(post =>
    `<div>${post.message} - by ${post.username}</div>`
  ).join('');
}

// Initialize app
loadPosts();
const unsubscribe = subscribeToPostUpdates();
```


### Using WebsimSocket and useQuery

// Barebones React 18 setup:
// Babel is not needed, as long as files using JSX are saved as .jsx.
index.html
```
<html>
<head>
  <script type="importmap">
    {
      "imports": {
        "react": "https://esm.sh/react@18.3.1?dev",
        "react/jsx-dev-runtime": "https://esm.sh/react@18.3.1/jsx-dev-runtime",
        "react/jsx-runtime": "https://esm.sh/react@18.3.1/jsx-runtime",
        "react-dom/client": "https://esm.sh/react-dom@18.3.1/client?dev",
        "@websim/use-query": "https://esm.websim.com/@websim/use-query",
        "@websim/websim-socket": "https://esm.websim.com/@websim/websim-socket",
      }
    }
  </script>
  <script src="https://cdn.tailwindcss.com"></script>
  <link rel="stylesheet" href="styles.css">
</head>
<body>
  <div id="root"></div>
  <script type="module" src="app.jsx"></script>
</body>
</html>
```

app.jsx
```
import React from 'react';
import { createRoot } from 'react-dom/client';
import { WebsimSocket, useQuery } from '@websim/use-query';

const room = new WebsimSocket();

function App() {
  const {data: posts, loading} = useQuery(room.collection('post'));

  return <div>
    {loading ? <div>Loading...</div> : <div>
      {posts.map((post) => <div key={post.id}>{post.message}</div>)}
    </div>}
  </div>
}

const root = createRoot(document.getElementById('root'));
root.render(<App />)
```

NOTE: remember to put the schema in the websim.config.json file.

  </records>
  <tips-and-advice>
    1. Users already have usernames and avatars, and they're automatically added to records. Don't request usernames or make users sign in
    2. IMPORTANT: You can get any user's avatar image by using the user's username at this path: https://images.websim.com/avatar/${user.username}
    3. Keeping a realtime UI in sync with the latest list of records or presence data is much easier using React.
    4. You can create relative deeplinks to specific data views using URL parameters, e.g., `?recordType=post&recordId=123`. This allows sharing specific states of the application. For example, you can create a link to a specific post or user profile.
    5. when creating shareable links, use window.baseUrl instead of window.location.origin + window.location.pathname for relative linking.
    6. Store user_id in collection instead of storing username. Do not store username. username can always be looked up by joining against the user collection.
  </tips-and-advice>
</websim-database-documentation>