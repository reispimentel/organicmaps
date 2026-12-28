#include "map/bookmark_name_index.hpp"

#include "search/common.hpp"

#include "indexer/search_string_utils.hpp"

#include "base/checked_cast.hpp"
#include "base/string_utils.hpp"

#include <algorithm>
#include <limits>
#include <tuple>

namespace
{
std::string MakeBookmarkKey(std::string_view text, bool isQuery)
{
  std::vector<strings::UniString> tokens;
  bool const prefix = search::TokenizeStringAndCheckIfLastTokenIsPrefix(text, tokens);
  std::string key;
  // Sorting every suffix of a long, repetitive imported name can take quadratic time.
  // Use the search scorer's name limit, but never silently drop words from the query.
  if (tokens.size() > search::kMaxNumTokens)
  {
    if (isQuery)
      return {};
    tokens.resize(search::kMaxNumTokens);
  }
  else
    key.reserve(text.size() + 1);

  // The trailing space sorts an exact title first and makes "park " exclude "parker".
  for (auto const & token : tokens)
  {
    key += strings::ToUtf8(token);
    key += ' ';
  }
  if (isQuery && prefix)
    key.pop_back();
  return key;
}
}  // namespace

std::string BookmarkNameIndex::Normalize(std::string_view title)
{
  return MakeBookmarkKey(title, false /* isQuery */);
}

auto BookmarkNameIndex::SortKey(Word word) const
{
  auto const & title = m_titles[word.m_title];
  return std::tuple(word.m_offset != 0, std::string_view(title.m_key).substr(word.m_offset), title.m_id);
}

BookmarkNameIndex::Ptr BookmarkNameIndex::Update(Ptr const & current, Changes changes)
{
  if (changes.empty())
    return current;

  for (auto & [id, title] : changes)
    if (!title.empty())
      title = Normalize(title);

  // Keep the relative order of unchanged words, even when their titles move to new slots.
  uint32_t constexpr kRemoved = std::numeric_limits<uint32_t>::max();
  std::vector<uint32_t> remap;
  uint32_t kept = 0;
  size_t wordCount = current ? current->m_words.size() : 0;
  if (current)
  {
    remap.reserve(current->m_titles.size());
    for (auto const & title : current->m_titles)
    {
      auto const it = changes.find(title.m_id);
      if (it != changes.end() && it->second != title.m_key)
      {
        wordCount -= std::ranges::count(title.m_key, ' ');
        remap.push_back(kRemoved);
        continue;
      }
      if (it != changes.end())
      {
        changes.erase(it);
        if (changes.empty())
          return current;
      }
      remap.push_back(kept++);
    }
  }

  std::erase_if(changes, [](auto const & change) { return change.second.empty(); });
  if (kept == remap.size() && changes.empty())
    return current;
  if (kept == 0 && changes.empty())
    return nullptr;

  auto next = std::make_shared<BookmarkNameIndex>();
  auto & titles = next->m_titles;
  auto & words = next->m_words;
  auto const titleCount = base::checked_cast<uint32_t>(kept + changes.size());
  titles.reserve(titleCount);
  for (size_t i = 0; i < remap.size(); ++i)
    if (remap[i] != kRemoved)
      titles.push_back(current->m_titles[i]);
  for (auto & [id, key] : changes)
  {
    wordCount += std::ranges::count(key, ' ');
    titles.push_back({id, std::move(key)});
  }

  words.reserve(wordCount);
  if (kept > 0)
  {
    for (auto const word : current->m_words)
      if (remap[word.m_title] != kRemoved)
        words.push_back({remap[word.m_title], word.m_offset});
  }

  auto const sorted = words.size();
  for (uint32_t slot = kept; slot < titleCount; ++slot)
  {
    auto const & key = titles[slot].m_key;
    for (size_t pos = 0; pos < key.size(); pos = key.find(' ', pos) + 1)
      words.push_back({slot, base::checked_cast<uint32_t>(pos)});
  }
  auto const less = [&next](Word a, Word b) { return next->SortKey(a) < next->SortKey(b); };
  auto const middle = words.begin() + sorted;
  std::sort(middle, words.end(), less);
  std::inplace_merge(words.begin(), middle, words.end(), less);
  return next;
}

BookmarkNameIndex::Matches BookmarkNameIndex::Search(std::string_view query) const
{
  Matches matches;
  auto const key = MakeBookmarkKey(query, true /* isQuery */);
  if (key.empty())
    return matches;

  // Search title starts first. Each ID contributes at most kMaxNumTokens words across both ranges,
  // so we visit at most (kMaxMatches - 1) * kMaxNumTokens + 1 matching entries.
  for (bool later : {false, true})
  {
    auto const first = std::tuple(later, std::string_view(key), kml::MarkId{0});
    auto it = std::ranges::lower_bound(m_words, first, {}, [this](Word word) { return SortKey(word); });
    for (; it != m_words.end(); ++it)
    {
      auto const [isLater, suffix, id] = SortKey(*it);
      if (isLater != later || !suffix.starts_with(key))
        break;
      if (std::ranges::find(matches, id, &Match::first) != matches.end())
        continue;
      matches.emplace_back(id, m_titles[it->m_title].m_key);
      if (matches.size() == kMaxMatches)
        return matches;
    }
  }
  return matches;
}
