#include "testing/testing.hpp"

#include "map/bookmark_name_index.hpp"

#include "search/common.hpp"

#include <algorithm>
#include <string>
#include <string_view>
#include <tuple>
#include <vector>

namespace bookmark_name_index_tests
{
using Ids = kml::MarkIdCollection;
using Index = BookmarkNameIndex;

Ids Search(Index const & index, std::string_view query)
{
  Ids ids;
  for (auto const & match : index.Search(query))
    ids.push_back(match.first);
  return ids;
}

UNIT_TEST(BookmarkNameIndex_OrderedWords)
{
  auto const index = Index::Update(nullptr, {{1, "West Park"}, {2, "Parker"}, {3, "Park Avenue"}, {4, "Park"}});
  TEST(index, ());
  TEST_EQUAL(Search(*index, "park"), Ids({4, 3, 2}), ());
  TEST_EQUAL(Search(*index, "park "), Ids({4, 3, 1}), ());
  TEST_EQUAL(Search(*index, "park AV"), Ids({3}), ());
  for (auto const query : {"", " / ", "ark", "par ave", "park av ", "park west", "park lane"})
    TEST(Search(*index, query).empty(), (query));
}

UNIT_TEST(BookmarkNameIndex_Normalization)
{
  std::string const title = "Café de São-Miguel";
  auto const index = Index::Update(nullptr, {{1, title}, {2, "Москва — Центр"}, {3, "東京 駅"}});
  TEST(index, ());
  TEST_EQUAL(Search(*index, "CAFE de sa"), Ids({1}), ());
  TEST(Search(*index, "cafe sao").empty(), ());
  TEST_EQUAL(Search(*index, "москва цен"), Ids({2}), ());
  TEST_EQUAL(Search(*index, "駅"), Ids({3}), ());
  auto const matches = index->Search("sao / mig");
  TEST_EQUAL(matches.size(), 1, ());
  TEST_EQUAL(matches.front().second, Index::Normalize(title), ());
}

UNIT_TEST(BookmarkNameIndex_IncrementalUpdates)
{
  TEST(!Index::Update(nullptr, {{1, ""}, {2, "!!"}}), ());
  auto const first = Index::Update(nullptr, {{1, "The Bay"}, {2, "Bay Hotel"}, {3, "Park"}});
  TEST(first, ());
  TEST(Index::Update(first, {{1, "the-bay"}, {4, ""}}) == first, ());
  auto const second = Index::Update(first, {{1, ""}, {3, "Bay"}, {4, "West Bay"}});
  TEST(second, ());
  TEST_EQUAL(Search(*second, "bay"), Ids({3, 2, 4}), ());
  TEST(Search(*second, "park").empty(), ());
  TEST_EQUAL(Search(*first, "bay"), Ids({2, 1}), ());
  TEST_EQUAL(Search(*first, "park"), Ids({3}), ());
  TEST(!Index::Update(second, {{2, ""}, {3, ""}, {4, ""}}), ());
}

UNIT_TEST(BookmarkNameIndex_WordOffsetsAndDuplicates)
{
  auto const index = Index::Update(
      nullptr, {{9, std::string(70000, 'x') + " Mill"}, {6, "Mill Mill Mill"}, {3, "Mill Mill Mill"}, {8, "Sawmill"}});
  TEST(index, ());
  TEST_EQUAL(Search(*index, "mill"), Ids({3, 6, 9}), ());
  TEST_EQUAL(Search(*index, "mill mill"), Ids({3, 6}), ());
}

UNIT_TEST(BookmarkNameIndex_TokenLimit)
{
  std::string title;
  for (size_t i = 1; i < search::kMaxNumTokens; ++i)
    title += "a ";
  title += "Park";
  auto const index = Index::Update(nullptr, {{1, title + " East"}});
  TEST(index, ());
  TEST_EQUAL(Search(*index, "Park"), Ids({1}), ());
  TEST_EQUAL(Search(*index, title), Ids({1}), ());
  TEST(Search(*index, "East").empty(), ());
  // Truncating the query instead of rejecting it would incorrectly match the indexed prefix.
  TEST(Search(*index, title + " West").empty(), ());
}

UNIT_TEST(BookmarkNameIndex_RepeatedWordsDoNotHideLaterMatches)
{
  std::string repeated;
  for (size_t i = 0; i < search::kMaxNumTokens; ++i)
    repeated += "a ";
  auto const index = Index::Update(nullptr, {{1, repeated}, {2, repeated}, {3, "West A Zone"}});
  TEST(index, ());
  TEST_EQUAL(Search(*index, "a "), Ids({1, 2, 3}), ());
}

// The generated names and prefixes use lowercase ASCII to keep this scan independent of the tokenizer.
Ids Scan(Index::Changes const & names, std::string_view prefix)
{
  std::vector<std::tuple<bool, std::string_view, kml::MarkId>> matches;
  for (auto const & [id, name] : names)
  {
    for (size_t pos = 0; pos < name.size(); ++pos)
      if ((pos == 0 || name[pos - 1] == ' ') && name.compare(pos, prefix.size(), prefix) == 0)
        matches.emplace_back(pos != 0, std::string_view(name).substr(pos), id);
  }
  std::sort(matches.begin(), matches.end());
  Ids ids;
  for (auto const & [later, suffix, id] : matches)
  {
    if (std::ranges::find(ids, id) == ids.end())
      ids.push_back(id);
    if (ids.size() == Index::kMaxMatches)
      break;
  }
  return ids;
}

UNIT_TEST(BookmarkNameIndex_BatchesMatchFullScan)
{
  Index::Changes names;
  for (kml::MarkId i = 1; i <= 100; ++i)
    names.emplace(i, (i % 2 == 0 ? "west bay " : "bay road bay ") + std::to_string(i));
  auto index = Index::Update(nullptr, names);
  for (kml::MarkId i = 1; i <= 50; ++i)
  {
    names.erase(i);
    names[100 + i] = "bay " + std::to_string(i);
    index = Index::Update(index, {{i, ""}, {100 + i, names.at(100 + i)}});
    TEST(index, (i));
    for (auto const query : {"bay", "bay 1", "bay r", "west", "road bay 3", "ay", "west b"})
      TEST_EQUAL(Search(*index, query), Scan(names, query), (i, query));
  }
}
}  // namespace bookmark_name_index_tests
