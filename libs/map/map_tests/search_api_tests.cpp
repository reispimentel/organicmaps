// NOTE: the purpose of this test is to test interaction between
// SearchAPI and search engine. If you would like to test search
// engine behaviour, please, consider implementing another search
// integration test.

#include "testing/testing.hpp"

#include "generator/generator_tests_support/test_feature.hpp"

#include "search/search_tests_support/test_results_matching.hpp"
#include "search/search_tests_support/test_with_custom_mwms.hpp"

#include "map/bookmarks_search_params.hpp"
#include "map/framework.hpp"
#include "map/map_tests/test_gui_thread.hpp"
#include "map/search_api.hpp"
#include "map/viewport_search_params.hpp"

#include "drape_frontend/drape_frontend_tests/visual_params_fixture.hpp"

#include "storage/country_info_getter.hpp"
#include "storage/downloader_search_params.hpp"
#include "storage/storage.hpp"

#include "indexer/classificator.hpp"

#include "platform/gui_thread.hpp"
#include "platform/settings.hpp"

#include "base/scope_guard.hpp"
#include "base/waiter.hpp"

#include <chrono>
#include <functional>
#include <future>
#include <memory>
#include <string>
#include <utility>

namespace search_api_tests
{
using namespace search::tests_support;
using namespace generator::tests_support;
using namespace search;
using namespace std;
using namespace storage;

namespace
{
using Rules = vector<shared_ptr<MatchingRule>>;

struct TestCafe : public TestPOI
{
public:
  TestCafe(m2::PointD const & center, string const & name, string const & lang) : TestPOI(center, name, lang)
  {
    SetTypes({{"amenity", "cafe"}});
  }

  ~TestCafe() override = default;
};

class Delegate : public SearchAPI::Delegate
{
public:
  ~Delegate() override = default;

  // SearchAPI::Delegate overrides:
  void RunUITask(function<void()> fn) override { fn(); }
};

class SearchAPITest : public generator::tests_support::TestWithCustomMwms
{
public:
  SearchAPITest()
    : m_infoGetter(CountryInfoReader::CreateCountryInfoGetter(GetPlatform()))
    , m_api(m_dataSource, m_storage, *m_infoGetter, 1 /* numThreads */, m_delegate)
  {}

protected:
  Storage m_storage;
  unique_ptr<CountryInfoGetter> m_infoGetter;
  Delegate m_delegate;
  SearchAPI m_api;
};

UNIT_CLASS_TEST(SearchAPITest, MultipleViewportsRequests)
{
  TestCafe cafe1(m2::PointD(0, 0), "cafe 1", "en");
  TestCafe cafe2(m2::PointD(0.5, 0.5), "cafe 2", "en");
  TestCafe cafe3(m2::PointD(10, 10), "cafe 3", "en");
  TestCafe cafe4(m2::PointD(10.5, 10.5), "cafe 4", "en");

  auto const id = BuildCountry("Wonderland", [&](TestMwmBuilder & builder)
  {
    builder.Add(cafe1);
    builder.Add(cafe2);
    builder.Add(cafe3);
    builder.Add(cafe4);
  });

  ViewportSearchParams params;
  params.m_query = "cafe ";
  params.m_inputLocale = "en";

  auto const firstCompletion = make_shared<promise<Results>>();
  auto first = firstCompletion->get_future();
  params.m_onCompleted = [firstCompletion](Results results) { firstCompletion->set_value(std::move(results)); };
  TEST(m_api.SearchInViewport(params), ());
  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));
  TEST(first.wait_for(chrono::seconds(10)) == future_status::ready, ());
  auto const firstResults = first.get();
  TEST(firstResults.IsEndedNormal(), ());
  TEST(MatchResults(m_dataSource, {ExactMatch(id, cafe1), ExactMatch(id, cafe2)}, firstResults), ());

  auto const nextCompletion = make_shared<promise<Results>>();
  auto next = nextCompletion->get_future();
  params.m_onCompleted = [nextCompletion](Results results) { nextCompletion->set_value(std::move(results)); };
  TEST(!m_api.SearchInViewport(params), ());
  m_api.OnViewportChanged(m2::RectD(9, 9, 11, 11));
  TEST(next.wait_for(chrono::seconds(10)) == future_status::ready, ());
  auto const nextResults = next.get();
  TEST(nextResults.IsEndedNormal(), ());
  TEST(MatchResults(m_dataSource, {ExactMatch(id, cafe3), ExactMatch(id, cafe4)}, nextResults), ());
}

UNIT_CLASS_TEST(SearchAPITest, ViewportPastAntimeridian)
{
  TestCafe cafe1(m2::PointD(0, 0), "cafe 1", "en");
  TestCafe cafe2(m2::PointD(0.5, 0.5), "cafe 2", "en");
  TestCafe cafe3(m2::PointD(10, 10), "cafe 3", "en");

  auto const id = BuildCountry("Wonderland", [&](TestMwmBuilder & builder)
  {
    builder.Add(cafe1);
    builder.Add(cafe2);
    builder.Add(cafe3);
  });

  promise<void> promise;
  auto future = promise.get_future();

  ViewportSearchParams params;
  params.m_query = "cafe ";
  params.m_inputLocale = "en";
  params.m_onCompleted = [&](Results const & results)
  {
    TEST(!results.IsEndedCancelled(), ());
    if (!results.IsEndMarker())
      return;

    Rules const rules = {ExactMatch(id, cafe1), ExactMatch(id, cafe2)};
    TEST(MatchResults(m_dataSource, rules, results), ());
    promise.set_value();
  };

  // The map scrolled past the antimeridian reports the viewport shifted by the whole world.
  m_api.OnViewportChanged(m2::RectD(359, -1, 361, 1));
  m_api.SearchInViewport(params);
  future.wait();
}

UNIT_CLASS_TEST(SearchAPITest, CancelBeforeFirstViewport)
{
  int cancelled = 0;
  // The delegate runs UI tasks inline. Each request must finish exactly once without a viewport.
  auto const checkCancellation = [&](Mode mode, auto start)
  {
    cancelled = 0;
    TEST(start(), ());
    TEST_EQUAL(cancelled, 0, ());
    TEST(start(), ());
    TEST_EQUAL(cancelled, 1, ());
    m_api.CancelSearch(mode);
    TEST_EQUAL(cancelled, 2, ());
    m_api.CancelSearch(mode);
    TEST_EQUAL(cancelled, 2, ());
  };

  EverywhereSearchParams params;
  params.m_query = "Warehouse";
  params.m_onResults = [&](Results results)
  {
    TEST(results.IsEndedCancelled(), ());
    TEST_EQUAL(results.GetCount(), 0, ());
    ++cancelled;
  };

  checkCancellation(Mode::Everywhere, [&] { return m_api.SearchEverywhere(params); });

  BookmarksSearchParams bookmarks;
  bookmarks.m_query = "Warehouse";
  bookmarks.m_onResults = [&](BookmarksSearchParams::Results ids, BookmarksSearchParams::Status status)
  {
    TEST_EQUAL(status, BookmarksSearchParams::Status::Cancelled, ());
    TEST(ids.empty(), ());
    ++cancelled;
  };
  checkCancellation(Mode::Bookmarks, [&] { return m_api.SearchInBookmarks(bookmarks); });

  DownloaderSearchParams downloader;
  downloader.m_query = "France";
  downloader.m_onResults = [&](DownloaderSearchResults results)
  {
    TEST(results.m_endMarker, ());
    TEST(results.m_results.empty(), ());
    TEST_EQUAL(results.m_query, downloader.m_query, ());
    ++cancelled;
  };
  checkCancellation(Mode::Downloader, [&] { return m_api.SearchInDownloader(downloader); });
}

UNIT_CLASS_TEST(SearchAPITest, Cancellation)
{
  TestCafe cafe(m2::PointD(0, 0), "cafe", "en");

  auto const id = BuildCountry("Wonderland", [&](TestMwmBuilder & builder) { builder.Add(cafe); });

  EverywhereSearchParams commonParams;
  commonParams.m_query = "cafe ";
  commonParams.m_inputLocale = "en";

  {
    auto params = commonParams;

    promise<void> promise;
    auto future = promise.get_future();

    params.m_onResults = [&](Results const & results)
    {
      TEST(!results.IsEndedCancelled(), ());

      if (!results.IsEndMarker())
        return;

      Rules const rules = {ExactMatch(id, cafe)};
      TEST(MatchResults(m_dataSource, rules, results), ());

      promise.set_value();
    };

    m_api.OnViewportChanged(m2::RectD(0.0, 0.0, 1.0, 1.0));
    m_api.SearchEverywhere(params);
    future.wait();
  }

  {
    auto params = commonParams;

    promise<void> promise;
    auto future = promise.get_future();

    params.m_timeout = chrono::seconds(-1);

    params.m_onResults = [&](Results const & results)
    {
      // The deadline has fired but Search API does not expose it.
      TEST(!results.IsEndedCancelled(), ());

      if (!results.IsEndMarker())
        return;

      Rules const rules = {ExactMatch(id, cafe)};
      TEST(MatchResults(m_dataSource, rules, results), ());

      promise.set_value();
    };

    // Force the search by changing the viewport.
    m_api.OnViewportChanged(m2::RectD(0.0, 0.0, 2.0, 2.0));
    m_api.SearchEverywhere(params);
    future.wait();
  }
}

class BookmarkSearchTest : public df::test_support::VisualParamsFixture
{
  // Install the queue before Framework starts its workers and restore it after they stop.
  struct Gui
  {
    Gui()
    {
      auto loop = make_unique<map_tests::TestGuiThread>();
      m_loop = loop.get();
      GetPlatform().SetGuiThread(std::move(loop));
    }
    ~Gui() { GetPlatform().SetGuiThread(make_unique<platform::GuiThread>()); }

    map_tests::TestGuiThread * m_loop;
  };

public:
  BookmarkSearchTest()
  {
    m_manager.EnableTestMode(true);
    m_group = m_manager.CreateBookmarkCategory("Family", false /* autoSave */);
    m_other = m_manager.CreateBookmarkCategory("Trips", false /* autoSave */);
  }

protected:
  kml::MarkId Add(string const & title, kml::MarkGroupId group)
  {
    kml::BookmarkData data{};
    kml::SetDefaultStr(data.m_name, "Original");
    kml::SetDefaultStr(data.m_customName, title);
    kml::SetDefaultStr(data.m_description, "Description");
    return m_manager.GetEditSession().CreateBookmark(std::move(data), group)->GetId();
  }

  void Drain(Platform::Thread thread = Platform::Thread::File)
  {
    auto done = make_shared<base::Waiter>();
    GetPlatform().RunTask(thread, [done] { done->Notify(); });
    TEST_NOT_EQUAL(done->Wait(chrono::seconds(10)), base::Waiter::Result::Timeout, ());
    m_gui.m_loop->Drain();
  }

  void StartSearch(string query, Results & last, bool category = false)
  {
    m_batches = 0;
    EverywhereSearchParams params;
    params.m_query = std::move(query);
    params.m_inputLocale = "en";
    params.m_isCategory = category;
    params.m_onResults = [this, &last](Results results)
    {
      ++m_batches;
      TEST(!results.IsEndedCancelled(), ());
      TEST(!last.IsEndMarker(), ());
      TEST_GREATER_OR_EQUAL(results.GetCount(), last.GetCount(), ());
      for (size_t i = 0; i < last.GetCount(); ++i)
      {
        TEST_EQUAL(results[i].GetResultType(), last[i].GetResultType(), (i));
        TEST_EQUAL(results[i].GetString(), last[i].GetString(), (i));
      }
      for (size_t i = 0; i < results.GetCount(); ++i)
        TEST_EQUAL(results[i].GetPositionInResults(), static_cast<int32_t>(i), ());
      last = std::move(results);
    };
    TEST(m_api.SearchEverywhere(std::move(params)), ());
  }

  Results Search(string query, bool category = false)
  {
    Results last;
    StartSearch(std::move(query), last, category);
    m_gui.m_loop->RunUntil([&] { return last.IsEndMarker(); });
    return last;
  }

  Gui m_gui;
  Framework m_framework{{}, false /* loadMaps */};
  BookmarkManager & m_manager = m_framework.GetBookmarkManager();
  SearchAPI & m_api = m_framework.GetSearchAPI();
  kml::MarkGroupId m_group;
  kml::MarkGroupId m_other;
  size_t m_batches = 0;
};

UNIT_CLASS_TEST(BookmarkSearchTest, EverywhereBookmarkTitles)
{
  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));
  auto const first = Add("Warehouse 2", m_group);
  auto const second = Add("Warehouse 21", m_other);
  m_manager.GetEditSession().SetIsVisible(m_group, false);
  Drain();
  auto const results = Search("Warehouse 2");
  TEST_EQUAL(results.GetCount(), 2, ());
  TEST_EQUAL(results[0].GetBookmarkId(), first, ());
  TEST_EQUAL(results[0].GetAddress(), "Family", ());
  TEST_EQUAL(results[1].GetBookmarkId(), second, ());
  TEST(!m_manager.IsVisible(m_group), ());
  for (auto query : {"Original", "Description"})
    TEST_EQUAL(Search(query).GetCount(), 0, (query));
}

UNIT_CLASS_TEST(BookmarkSearchTest, PublishedBeforeFirstViewport)
{
  Results results;
  StartSearch("Warehouse", results);
  auto const id = Add("Warehouse 2", m_group);
  Drain();
  TEST_EQUAL(m_batches, 0, ());

  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));
  m_gui.m_loop->RunUntil([&] { return results.IsEndMarker(); });
  TEST_EQUAL(results.GetCount(), 1, ());
  TEST_EQUAL(results[0].GetBookmarkId(), id, ());
}

UNIT_CLASS_TEST(BookmarkSearchTest, PendingRenameAndDeletion)
{
  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));
  auto const first = Add("Warehouse 2", m_group);
  auto const second = Add("Warehouse 21", m_other);
  Drain();
  TEST_EQUAL(Search("Warehouse").GetCount(), 2, ());

  {
    auto release = make_shared<base::Waiter>();
    GetPlatform().RunTask(Platform::Thread::File, [release] { release->Wait(); });
    SCOPE_GUARD(unblock, [&] { release->Notify(); });
    m_manager.GetEditSession().GetBookmarkForEdit(first)->SetCustomName("Observatory");
    m_framework.DeleteBookmarksAndTracks({second}, {}, {});
    // Location updates must remain free to run while the index writer is blocked.
    Drain(Platform::Thread::Background);
    TEST_EQUAL(Search("Warehouse").GetCount(), 0, ());
    TEST_EQUAL(Search("Observatory").GetCount(), 0, ());
  }
  Drain();
  auto const results = Search("Observatory");
  TEST_EQUAL(results.GetCount(), 1, ());
  TEST_EQUAL(results[0].GetBookmarkId(), first, ());
}

UNIT_CLASS_TEST(BookmarkSearchTest, CategoryShortcutSkipsBookmarks)
{
  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));
  auto const id = Add("Cafe", m_group);
  Drain();
  auto const results = Search("cafe ");
  TEST_GREATER(results.GetCount(), 0, ());
  TEST_EQUAL(results[0].GetBookmarkId(), id, ());
  TEST_EQUAL(Search("cafe ", true /* category */).GetCount(), 0, ());
}

UNIT_CLASS_TEST(BookmarkSearchTest, CoordinateBeforeMatchingBookmark)
{
  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));
  for (auto const title : {"7 11", "53.898 27.551", "O 152 345"})
  {
    auto const id = Add(title, m_group);
    Drain();
    auto const results = Search(title);
    TEST_EQUAL(results.GetCount(), 2, (title));
    TEST_EQUAL(results[0].GetResultType(), Result::Type::LatLon, (title));
    TEST_EQUAL(results[1].GetResultType(), Result::Type::Bookmark, (title));
    TEST_EQUAL(results[1].GetBookmarkId(), id, (title));
  }
}

UNIT_CLASS_TEST(BookmarkSearchTest, MapLanguageRefreshesBothSearches)
{
  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));
  string saved;
  bool const hadSetting = settings::Get(settings::kMapLanguageCode, saved);
  SCOPE_GUARD(restoreLanguage, [&]
  {
    m_framework.SetMapLanguageCode(saved);
    if (!hadSetting)
      settings::Delete(settings::kMapLanguageCode);
  });
  m_framework.SetMapLanguageCode("en");
  kml::BookmarkData data{};
  kml::SetDefaultStr(data.m_name, "Bridge");
  data.m_name[StringUtf8Multilang::GetLangIndex("de")] = "Brücke";
  auto const bridge = m_manager.GetEditSession().CreateBookmark(std::move(data), m_group)->GetId();
  m_manager.SetNotificationsEnabled(false);
  auto const cabin = Add("Cabin", m_other);
  m_framework.SetMapLanguageCode("de");
  m_manager.SetNotificationsEnabled(true);
  Drain();
  auto const german = Search("brucke");
  TEST_EQUAL(german.GetCount(), 1, ());
  TEST_EQUAL(german[0].GetBookmarkId(), bridge, ());
  auto const pending = Search("Cabin");
  TEST_EQUAL(pending.GetCount(), 1, ());
  TEST_EQUAL(pending[0].GetBookmarkId(), cabin, ());

  m_manager.PrepareForSearch(m_group);
  bool completed = false;
  BookmarksSearchParams list{.m_query = "brucke", .m_groupId = m_group};
  list.m_onResults = [&](BookmarksSearchParams::Results ids, BookmarksSearchParams::Status status)
  {
    if (status == BookmarksSearchParams::Status::InProgress)
      return;
    TEST_EQUAL(status, BookmarksSearchParams::Status::Completed, ());
    TEST_EQUAL(ids, kml::MarkIdCollection{bridge}, ());
    completed = true;
  };
  TEST(m_api.SearchInBookmarks(std::move(list)), ());
  m_gui.m_loop->RunUntil([&] { return completed; });
}

UNIT_CLASS_TEST(BookmarkSearchTest, MixedBatchesPreserveMapRows)
{
  TEST_EQUAL(m_framework.RegisterMap(platform::LocalCountryFile::MakeForTesting("minsk-pass")).second,
             MwmSet::RegResult::Success, ());
  m_api.OnViewportChanged(mercator::RectByCenterLatLonAndSizeInMeters(53.898, 27.551, 5000));
  auto const ordinary = Search("hotel");
  TEST_GREATER(ordinary.GetCount(), 0, ());
  auto const hotel = Add("Hotel", m_other);
  Drain();
  auto const results = Search("hotel");
  TEST_GREATER(m_batches, 1, ());
  TEST_EQUAL(results.GetCount(), ordinary.GetCount() + 1, ());
  TEST_EQUAL(results[0].GetBookmarkId(), hotel, ());
  for (size_t i = 0; i < ordinary.GetCount(); ++i)
  {
    TEST_EQUAL(results[i + 1].GetResultType(), ordinary[i].GetResultType(), (i));
    TEST_EQUAL(results[i + 1].GetString(), ordinary[i].GetString(), (i));
    if (ordinary[i].GetResultType() == Result::Type::Feature)
      TEST_EQUAL(results[i + 1].GetFeatureID(), ordinary[i].GetFeatureID(), (i));
  }
}

UNIT_CLASS_TEST(BookmarkSearchTest, ResetDropsQueuedTitles)
{
  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));
  auto const id = Add("Warehouse", m_group);
  Drain();
  TEST_EQUAL(Search("Warehouse").GetCount(), 1, ());

  m_manager.GetEditSession().GetBookmarkForEdit(id)->SetCustomName("Library");
  m_api.ResetBookmarksEngine();
  Drain();
  TEST_EQUAL(Search("Library").GetCount(), 0, ());
}

UNIT_CLASS_TEST(SearchAPITest, BookmarksSearch)
{
  // BookmarkInfo stores a non-owning pointer, so each entry needs its own BookmarkData.
  vector<kml::BookmarkData> data(3);
  kml::SetDefaultStr(data[0].m_name, "R&R dinner");
  kml::SetDefaultStr(data[0].m_description, "They've got a cherry pie there that'll kill ya!");
  kml::SetDefaultStr(data[1].m_name, "Silver Mustang Casino");
  kml::SetDefaultStr(data[1].m_description, "Joyful place, owners Bradley and Rodney are very friendly!");
  kml::SetDefaultStr(data[2].m_name, "Great Northern Hotel");
  kml::SetDefaultStr(data[2].m_description, "Clean place with a reasonable price");

  vector<BookmarkInfo> marks;
  for (kml::MarkId i = 0; i < data.size(); ++i)
    marks.emplace_back(i, &data[i]);
  m_api.EnableIndexingOfBookmarksDescriptions(true);
  m_api.EnableIndexingOfBookmarkGroup(10, true /* enable */);
  m_api.OnBookmarksCreated(marks);
  m_api.OnViewportChanged(m2::RectD(-1, -1, 1, 1));

  auto runTest = [&](string const & query, kml::MarkGroupId const & groupId, vector<kml::MarkId> const & expected)
  {
    promise<vector<kml::MarkId>> idsPromise;
    auto idsFuture = idsPromise.get_future();

    BookmarksSearchParams params;
    params.m_query = query;
    params.m_onResults = [&](vector<kml::MarkId> const & results, BookmarksSearchParams::Status status)
    {
      if (status != BookmarksSearchParams::Status::Completed)
        return;
      idsPromise.set_value(results);
    };
    params.m_groupId = groupId;

    m_api.SearchInBookmarks(params);

    auto const ids = idsFuture.get();
    TEST_EQUAL(ids, expected, ());
  };

  string const query = "gread silver hotel";
  runTest(query, kml::kInvalidMarkGroupId, vector<kml::MarkId>());

  {
    vector<BookmarkGroupInfo> groupInfos;
    groupInfos.emplace_back(kml::MarkGroupId(10), vector<kml::MarkId>({0, 1}));
    groupInfos.emplace_back(kml::MarkGroupId(11), vector<kml::MarkId>({2}));
    m_api.OnBookmarksAttached(groupInfos);
  }

  runTest(query, kml::kInvalidMarkGroupId, vector<kml::MarkId>({1}));
  runTest(query, kml::MarkGroupId(11), {});
  m_api.EnableIndexingOfBookmarkGroup(11, true /* enable */);
  runTest(query, kml::kInvalidMarkGroupId, vector<kml::MarkId>({2, 1}));
  runTest(query, kml::MarkGroupId(11), vector<kml::MarkId>({2}));
  m_api.EnableIndexingOfBookmarkGroup(11, false /* enable */);
  runTest(query, kml::kInvalidMarkGroupId, vector<kml::MarkId>({1}));
  runTest(query, kml::MarkGroupId(11), {});
  m_api.EnableIndexingOfBookmarkGroup(11, true /* enable */);

  {
    vector<BookmarkGroupInfo> groupInfos;
    groupInfos.emplace_back(kml::MarkGroupId(10), vector<kml::MarkId>({1}));
    m_api.OnBookmarksDetached(groupInfos);
  }
  {
    vector<BookmarkGroupInfo> groupInfos;
    groupInfos.emplace_back(kml::MarkGroupId(11), vector<kml::MarkId>({1}));
    m_api.OnBookmarksAttached(groupInfos);
  }
  runTest(query, kml::MarkGroupId(11), vector<kml::MarkId>({2, 1}));

  m_api.ResetBookmarksEngine();
  runTest(query, kml::MarkGroupId(11), {});
}
}  // namespace
}  // namespace search_api_tests
