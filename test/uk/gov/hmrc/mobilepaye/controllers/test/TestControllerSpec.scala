/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.mobilepaye.controllers.test

import org.mongodb.scala.SingleObservableFuture
import play.api.libs.json.Json
import play.api.mvc.AnyContentAsEmpty
import play.api.test.FakeRequest
import play.api.test.Helpers.{contentAsJson, status, stubControllerComponents}
import uk.gov.hmrc.mobilepaye.repository.admin.AdminRepository
import uk.gov.hmrc.mobilepaye.repository.{DeceasedStatusCacheMongo, P800CacheMongo}
import uk.gov.hmrc.mobilepaye.utils.BaseSpec
import uk.gov.hmrc.mongo.test.MongoSupport

class TestControllerSpec extends BaseSpec with MongoSupport {

  val fakeRequest: FakeRequest[AnyContentAsEmpty.type] = FakeRequest()

  val repository: AdminRepository = new AdminRepository(mongoComponent)
  val p800CacheRepo: P800CacheMongo = new P800CacheMongo(mongoComponent, appConfig, encryptionEnabled = true)
  val deceasedStatusCache: DeceasedStatusCacheMongo = new DeceasedStatusCacheMongo(mongoComponent, appConfig)

  val underTest = new TestController(repository, p800CacheRepo, deceasedStatusCache, stubControllerComponents())

  "getCidCacheEntry" should {
    "return deceased status and 200 when present in cache" in {
      dropDeceasedStatusCache()
      deceasedStatusCache.add(nino, true).futureValue

      val result = underTest.getCidCacheEntry(nino)(fakeRequest)

      status(result) should be (200)
      contentAsJson(result) should be (Json.toJson(
        "deceased" -> true
      ))

      dropDeceasedStatusCache()
    }

    "return 404 when not present in cache" in {
      dropDeceasedStatusCache()

      val result = underTest.getCidCacheEntry(nino)(fakeRequest)

      status(result) should be(404)

      dropDeceasedStatusCache()
    }

  }

  "addCidCacheEntry" should {
    "add entry to the cache and return 200" in {
      dropDeceasedStatusCache()

      val result = underTest.addCidCacheEntry(nino, true)(fakeRequest)

      status(result) should be(200)

      deceasedStatusCache.get(nino).futureValue should be(Some(true))

      dropDeceasedStatusCache()
    }
  }

  "deleteCidCacheEntry" should {
    "delete entry from the cache and return 200" in {
      dropDeceasedStatusCache()
      deceasedStatusCache.add(nino, true).futureValue
      deceasedStatusCache.get(nino).futureValue should be(Some(true))

      val result = underTest.deleteCidCacheEntry(nino)(fakeRequest)

      status(result) should be(200)

      deceasedStatusCache.get(nino).futureValue should be(None)

      dropDeceasedStatusCache()
    }
  }

  private def dropDeceasedStatusCache(): Unit = {
    deceasedStatusCache.collection.drop().toFuture().futureValue
  }

}
